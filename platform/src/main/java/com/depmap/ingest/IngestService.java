package com.depmap.ingest;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;
import com.depmap.graph.GraphCounts;
import com.depmap.graph.GraphWriter;
import com.depmap.graph.ServiceMeta;
import com.depmap.merge.MergeEngine;
import com.depmap.merge.MergeResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Toplama turu (Mimari bölüm 6): tüm adapter'lar çalışır, kayıtlar {@link MergeEngine}'den geçer ve
 * {@link GraphWriter} ile yazılır. Grafı dolduran tek yol budur.
 *
 * <p>Adapter'lar ortak arayüzle gelir; yeni kaynak (ör. StaticAdapter) bu sınıf değişmeden tura girer.
 * Ayarı verilmemiş (devre dışı) kaynak çalıştırılmaz ve {@code sources}'ta görünmez; uyarısı durumda kalır.
 * Bir kaynağın hatası turu durdurmaz: o kaynak {@code FAILED} işaretlenir, diğerlerinin kayıtları
 * yazılır ve GraphWriter'ın birleştirme semantiği o kaynağın önceki kenarlarını korur.
 */
public class IngestService implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    private final List<SourceAdapter> adapters;
    private final MergeEngine engine;
    private final GraphWriter writer;
    private final List<ServiceMeta> services;
    private final Map<String, String> aliases;
    private final Clock clock;
    // Tetikleme isteği bekletmesin diye tur ortak havuzda değil, kendi tek thread'inde çalışır.
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "ingest");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean running = new AtomicBoolean();
    private final AtomicReference<IngestStatus> status;

    /**
     * @param services Service düğümlerine yazılacak katalog meta verisi
     * @param aliases alias -> kanonik servis adı
     * @param traceWindow TraceAdapter'ın Tempo sorgu penceresi; durumda {@code windowMinutes} olarak görünür
     */
    public IngestService(List<SourceAdapter> adapters, MergeEngine engine, GraphWriter writer,
            Collection<ServiceMeta> services, Map<String, String> aliases, Duration traceWindow, Clock clock) {
        this.adapters = List.copyOf(adapters);
        this.engine = Objects.requireNonNull(engine, "engine");
        this.writer = Objects.requireNonNull(writer, "writer");
        this.services = List.copyOf(services);
        this.aliases = Map.copyOf(aliases);
        this.clock = Objects.requireNonNull(clock, "clock");
        // Devre dışı kaynağın uyarısı ilk turdan önce de görünsün.
        this.status = new AtomicReference<>(IngestStatus.initial(traceWindow.toMinutes(), disabledWarnings()));
    }

    /** Turu arka planda başlatır; bir tur sürüyorsa yenisini başlatmaz. */
    public TriggerResult trigger() {
        if (!running.compareAndSet(false, true)) {
            return TriggerResult.ALREADY_RUNNING;
        }
        markRunning();
        try {
            executor.execute(this::runAndRelease);
        } catch (RejectedExecutionException e) {
            running.set(false);
            throw e;
        }
        return TriggerResult.STARTED;
    }

    /** Turu çağıranın thread'inde çalıştırır (zamanlayıcı ve testler); bir tur sürüyorsa çalıştırmaz. */
    public TriggerResult runNow() {
        if (!running.compareAndSet(false, true)) {
            return TriggerResult.ALREADY_RUNNING;
        }
        markRunning();
        runAndRelease();
        return TriggerResult.STARTED;
    }

    public IngestStatus status() {
        return status.get();
    }

    @Override
    public void close() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void markRunning() {
        status.updateAndGet(s -> new IngestStatus(IngestState.RUNNING, s.lastRunAt(), s.lastRunDurationMs(),
                s.windowMinutes(), s.sources(), s.counts(), s.warnings(), s.graphReady()));
    }

    private void runAndRelease() {
        try {
            runRound();
        } catch (RuntimeException e) {
            // runRound hataları kendisi raporlar; buraya düşen beklenmeyen hata turu kilitli bırakmasın.
            log.error("Toplama turu beklenmeyen hatayla bitti", e);
        } finally {
            running.set(false);
        }
    }

    private List<String> disabledWarnings() {
        return adapters.stream().filter(a -> !a.enabled()).flatMap(a -> a.warnings().stream()).toList();
    }

    static String emptySourceWarning(Source source) {
        if (source == Source.TRACE) {
            return "TRACE: pencerede servis çağrısı bulunamadı; yük üreteci çalışıyor mu?";
        }
        return source + ": pencerede kayıt bulunamadı";
    }

    private void runRound() {
        Instant startedAt = clock.instant();
        long startNanos = System.nanoTime();
        Map<Source, SourceState> sources = new EnumMap<>(Source.class);
        List<String> warnings = new ArrayList<>();
        List<RawRelation> records = new ArrayList<>();

        for (SourceAdapter adapter : adapters) {
            if (!adapter.enabled()) {
                warnings.addAll(adapter.warnings());
                continue;
            }
            try {
                List<RawRelation> collected = adapter.collect();
                records.addAll(collected);
                sources.put(adapter.source(), SourceState.OK);
                if (collected.isEmpty()) {
                    // Kaynak erişilebilir ama boş: FAILED değildir, yine de sessiz kalırsa harita eksik görünür.
                    warnings.add(emptySourceWarning(adapter.source()));
                }
                warnings.addAll(adapter.warnings());
            } catch (RuntimeException e) {
                sources.put(adapter.source(), SourceState.FAILED);
                warnings.add(adapter.source() + " kaynağı okunamadı: " + e.getMessage());
                log.warn("{} kaynağı okunamadı; tur diğer kaynaklarla sürüyor", adapter.source(), e);
            }
        }

        IngestStatus previous = status.get();
        IngestState state;
        GraphCounts counts = previous.counts();
        boolean ready = previous.graphReady();
        if (!sources.containsValue(SourceState.OK)) {
            // Yazılacak hiçbir şey yok; boş tur yazmak bilgi eklemez.
            state = IngestState.FAILED;
            warnings.add("Tüm kaynaklar başarısız; graf yazılmadı");
            log.error("Toplama turu: tüm kaynaklar başarısız, graf yazılmadı");
        } else {
            try {
                MergeResult result = engine.merge(records, aliases, startedAt);
                writer.write(result, services, startedAt);
                warnings.addAll(result.warnings());
                counts = writer.counts();
                ready = true;
                state = IngestState.IDLE;
            } catch (RuntimeException e) {
                state = IngestState.FAILED;
                warnings.add("Birleştirme veya yazım başarısız, graf değişmedi: " + e.getMessage());
                log.error("Toplama turu: birleştirme veya yazım başarısız, graf değişmedi", e);
            }
        }

        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
        status.set(new IngestStatus(state, startedAt, durationMs, previous.windowMinutes(), sources, counts, warnings,
                ready));
        log.info("Toplama turu bitti: state={}, kaynaklar={}, süre={} ms, sayılar={}", state, sources, durationMs,
                counts);
    }
}
