package com.depmap.ingest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;
import com.depmap.adapter.staticscan.ServiceScanner;
import com.depmap.adapter.staticscan.StaticAdapter;
import com.depmap.graph.GraphCounts;
import com.depmap.graph.GraphWriter;
import com.depmap.graph.ServiceMeta;
import com.depmap.merge.ConfidenceRules;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.MergeEngine;
import com.depmap.merge.MergeResult;
import com.depmap.merge.MergedEdge;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

/** Sahte adapter'lar ve sahte yazıcıyla tur orkestrasyonu; Neo4j gerekmez. */
class IngestServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-07T19:20:00Z");
    private static final ConfidenceRules DOC_RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, 7);
    private static final GraphCounts COUNTS = new GraphCounts(2, 1, 1);
    private static final List<ServiceMeta> SERVICES = List.of(
            new ServiceMeta("transfer", null, null, null, 1, false),
            new ServiceMeta("account", null, null, null, 1, false));

    private final GraphWriter writer = mock(GraphWriter.class);
    private IngestService service;

    @AfterEach
    void close() {
        if (service != null) {
            service.close();
        }
    }

    private IngestService service(SourceAdapter... adapters) {
        when(writer.counts()).thenReturn(COUNTS);
        service = new IngestService(List.of(adapters), new MergeEngine(new ConfidenceScorer(DOC_RULES)), writer,
                SERVICES, Map.of(), Duration.ofMinutes(15), Clock.fixed(NOW, ZoneOffset.UTC));
        return service;
    }

    @Test
    void beforeFirstRoundGraphIsNotReady() {
        IngestStatus status = service(adapter(Source.MANUAL, () -> List.of(call()))).status();

        assertThat(status.state()).isEqualTo(IngestState.IDLE);
        assertThat(status.graphReady()).isFalse();
        assertThat(status.lastRunAt()).isNull();
        assertThat(status.counts()).isNull();
    }

    @Test
    void failingAdapterDoesNotStopOthersAndIsReportedFailed() {
        IngestService ingest = service(
                adapter(Source.TRACE, () -> {
                    throw new IllegalStateException("Tempo erişilemedi");
                }),
                adapter(Source.MANUAL, () -> List.of(call())));

        assertThat(ingest.runNow()).isEqualTo(TriggerResult.STARTED);

        ArgumentCaptor<MergeResult> written = ArgumentCaptor.forClass(MergeResult.class);
        verify(writer).write(written.capture(), any(), any());
        assertThat(written.getValue().edges()).extracting(MergedEdge::from, MergedEdge::to)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(NodeRef.service("transfer"),
                        NodeRef.service("account")));

        IngestStatus status = ingest.status();
        assertThat(status.state()).isEqualTo(IngestState.IDLE);
        assertThat(status.sources()).containsEntry(Source.TRACE, SourceState.FAILED)
                .containsEntry(Source.MANUAL, SourceState.OK);
        assertThat(status.warnings()).anySatisfy(w -> assertThat(w).contains("TRACE").contains("Tempo erişilemedi"));
        assertThat(status.graphReady()).isTrue();
        assertThat(status.lastRunAt()).isEqualTo(NOW);
        assertThat(status.lastRunDurationMs()).isNotNull();
        assertThat(status.counts()).isEqualTo(COUNTS);
    }

    @Test
    void secondTriggerWhileRunningDoesNotStartAnotherRound() throws InterruptedException {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger collects = new AtomicInteger();
        IngestService ingest = service(adapter(Source.MANUAL, () -> {
            collects.incrementAndGet();
            entered.countDown();
            await(release);
            return List.of(call());
        }));

        assertThat(ingest.trigger()).isEqualTo(TriggerResult.STARTED);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        assertThat(ingest.status().state()).isEqualTo(IngestState.RUNNING);
        assertThat(ingest.trigger()).isEqualTo(TriggerResult.ALREADY_RUNNING);
        assertThat(ingest.runNow()).isEqualTo(TriggerResult.ALREADY_RUNNING);

        release.countDown();
        verify(writer, timeout(5000)).write(any(), any(), any());
        waitForState(ingest, IngestState.IDLE);
        assertThat(collects).hasValue(1);
    }

    @Test
    void allAdaptersFailingSkipsWriteAndFailsRound() {
        IngestService ingest = service(
                adapter(Source.TRACE, () -> {
                    throw new IllegalStateException("Tempo erişilemedi");
                }),
                adapter(Source.MANUAL, () -> {
                    throw new IllegalStateException("dosya okunamadı");
                }));

        ingest.runNow();

        verify(writer, never()).write(any(), any(), any());
        IngestStatus status = ingest.status();
        assertThat(status.state()).isEqualTo(IngestState.FAILED);
        assertThat(status.sources()).containsEntry(Source.TRACE, SourceState.FAILED)
                .containsEntry(Source.MANUAL, SourceState.FAILED);
        assertThat(status.graphReady()).isFalse();
        assertThat(status.lastRunAt()).isEqualTo(NOW);
    }

    @Test
    void failingWriteFailsRoundAndKeepsReadiness() {
        IngestService ingest = service(adapter(Source.MANUAL, () -> List.of(call())));
        ingest.runNow();
        assertThat(ingest.status().graphReady()).isTrue();

        doThrow(new IllegalStateException("Neo4j yazım hatası")).when(writer).write(any(), any(), any());
        ingest.runNow();

        IngestStatus status = ingest.status();
        assertThat(status.state()).isEqualTo(IngestState.FAILED);
        assertThat(status.graphReady()).isTrue();
        assertThat(status.counts()).isEqualTo(COUNTS);
        assertThat(status.sources()).containsEntry(Source.MANUAL, SourceState.OK);
        assertThat(status.warnings()).anySatisfy(w -> assertThat(w).contains("Neo4j yazım hatası"));
    }

    @Test
    void emptyTraceSourceIsOkWithWarning() {
        IngestService ingest = service(
                adapter(Source.TRACE, List::of),
                adapter(Source.MANUAL, () -> List.of(call())));

        ingest.runNow();

        IngestStatus status = ingest.status();
        assertThat(status.sources()).containsEntry(Source.TRACE, SourceState.OK);
        assertThat(status.warnings())
                .contains("TRACE: pencerede servis çağrısı bulunamadı; yük üreteci çalışıyor mu?");
    }

    @Test
    void emptyNonTraceSourceGetsGenericWarning() {
        IngestService ingest = service(
                adapter(Source.STATIC, List::of),
                adapter(Source.MANUAL, () -> List.of(call())));

        ingest.runNow();

        assertThat(ingest.status().warnings()).contains("STATIC: pencerede kayıt bulunamadı")
                .noneSatisfy(w -> assertThat(w).startsWith("MANUAL:"));
    }

    @Test
    void sourceWithRecordsGetsNoEmptyWarning() {
        IngestService ingest = service(adapter(Source.TRACE, () -> List.of(call())));

        ingest.runNow();

        assertThat(ingest.status().sources()).containsEntry(Source.TRACE, SourceState.OK);
        assertThat(ingest.status().warnings()).noneSatisfy(w -> assertThat(w).contains("bulunamadı"));
    }

    @Test
    void windowMinutesIsTempoLookbackInMinutes() {
        IngestStatus status = service(adapter(Source.MANUAL, () -> List.of(call()))).status();

        assertThat(status.windowMinutes()).isEqualTo(15L);
    }

    @Test
    void disabledAdapterIsNotRunNotListedAndItsWarningIsReported() {
        AtomicInteger collects = new AtomicInteger();
        SourceAdapter disabled = new SourceAdapter() {
            @Override
            public Source source() {
                return Source.STATIC;
            }

            @Override
            public List<RawRelation> collect() {
                collects.incrementAndGet();
                return List.of();
            }

            @Override
            public boolean enabled() {
                return false;
            }

            @Override
            public List<String> warnings() {
                return List.of("STATIC kaynağı yapılandırılmadı");
            }
        };
        IngestService ingest = service(disabled, adapter(Source.MANUAL, () -> List.of(call())));

        assertThat(ingest.status().warnings()).as("açılışta da görünür").contains("STATIC kaynağı yapılandırılmadı");
        ingest.runNow();

        IngestStatus status = ingest.status();
        assertThat(collects).hasValue(0);
        assertThat(status.sources()).containsOnlyKeys(Source.MANUAL);
        assertThat(status.warnings()).containsExactly("STATIC kaynağı yapılandırılmadı");
        assertThat(status.graphReady()).isTrue();
    }

    @Test
    // Adapter uyarısı olduğu gibi aktarılır; kaynağını metnin içinde kendisi söyler.
    void adapterWarningsAreReportedForTheRoundTheyBelongTo() {
        AtomicInteger round = new AtomicInteger();
        SourceAdapter warning = new SourceAdapter() {
            private List<String> warnings = List.of();

            @Override
            public Source source() {
                return Source.STATIC;
            }

            @Override
            public List<RawRelation> collect() {
                warnings = round.incrementAndGet() == 1 ? List.of("STATIC: Broken.java ayrıştırılamadı") : List.of();
                return List.of(call());
            }

            @Override
            public List<String> warnings() {
                return warnings;
            }
        };
        IngestService ingest = service(warning);

        ingest.runNow();
        assertThat(ingest.status().warnings()).containsExactly("STATIC: Broken.java ayrıştırılamadı");

        ingest.runNow();
        assertThat(ingest.status().warnings()).isEmpty();
    }

    @Test
    void staticRootThatDoesNotExistFailsOnlyThatSource(@TempDir Path tmp) {
        StaticAdapter staticAdapter = new StaticAdapter(List.of(tmp.resolve("missing")),
                new ServiceScanner(ServiceScanner.defaultDetectors()), Clock.fixed(NOW, ZoneOffset.UTC));
        IngestService ingest = service(staticAdapter, adapter(Source.MANUAL, () -> List.of(call())));

        ingest.runNow();

        IngestStatus status = ingest.status();
        assertThat(status.sources()).containsEntry(Source.STATIC, SourceState.FAILED)
                .containsEntry(Source.MANUAL, SourceState.OK);
        assertThat(status.warnings()).anySatisfy(w -> assertThat(w).contains("STATIC").contains("missing"));
        assertThat(status.graphReady()).isTrue();
    }

    // --- yardımcılar ---

    private static RawRelation call() {
        return new RawRelation(RelationType.CALLS, NodeRef.service("transfer"), NodeRef.service("account"),
                Source.MANUAL, NOW);
    }

    private static SourceAdapter adapter(Source source, Supplier<List<RawRelation>> collect) {
        return new SourceAdapter() {
            @Override
            public Source source() {
                return source;
            }

            @Override
            public List<RawRelation> collect() {
                return collect.get();
            }
        };
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitForState(IngestService ingest, IngestState expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (ingest.status().state() != expected && System.nanoTime() < deadline) {
            Thread.sleep(10);
        }
        assertThat(ingest.status().state()).isEqualTo(expected);
    }
}
