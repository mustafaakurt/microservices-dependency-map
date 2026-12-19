package com.depmap.adapter.trace;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;

/**
 * TRACE kaynağı: zaman penceresindeki trace'leri Tempo'da arar, her birini tek tek çeker ve
 * span'leri ham ilişkiye çevirir (Mimari bölüm 10, ek Tempo yapılandırması gerektirmez).
 *
 * <p>Çekilen trace sayısı {@code searchLimit} ile sınırlıdır; bu yüzden callCount gerçek trafik
 * hacmi değil, örnekteki gözlem sayısıdır.
 */
public class TraceAdapter implements SourceAdapter {

    /** Servisler arası span'i olmayan trace'ler (ör. health check) limiti harcamasın. */
    static final String SEARCH_QUERY = "{ kind = client || kind = producer || kind = consumer }";

    /**
     * Tempo 2.8+ TraceQL ipucu (deneysel). Sınır dolduğunda ipucusuz arama pencerenin eski bir dilimini
     * döndürür; ipucuyla en yeni trace'ler gelir, yeni oluşan nadir bir yol bir sonraki turda görülür.
     */
    static final String MOST_RECENT_HINT = " with (most_recent=true)";

    private static final Logger log = LoggerFactory.getLogger(TraceAdapter.class);

    private final TempoClient client;
    private final Duration lookback;
    private final int searchLimit;
    private final boolean mostRecent;
    private final Clock clock;
    private volatile List<String> warnings = List.of();

    public TraceAdapter(TempoClient client, Duration lookback, int searchLimit, boolean mostRecent, Clock clock) {
        this.client = Objects.requireNonNull(client, "client");
        this.lookback = Objects.requireNonNull(lookback, "lookback");
        if (searchLimit < 1) {
            throw new IllegalArgumentException("searchLimit en az 1 olmalı: " + searchLimit);
        }
        this.searchLimit = searchLimit;
        this.mostRecent = mostRecent;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public Source source() {
        return Source.TRACE;
    }

    @Override
    public List<RawRelation> collect() {
        warnings = List.of();
        Instant end = clock.instant();
        Instant start = end.minus(lookback);
        String query = mostRecent ? SEARCH_QUERY + MOST_RECENT_HINT : SEARCH_QUERY;
        List<TempoClient.SearchHit> hits = client.search(query, start, end, searchLimit);
        List<String> ids = new ArrayList<>(
                new LinkedHashSet<>(hits.stream().map(TempoClient.SearchHit::traceId).toList()));
        boolean limitReached = ids.size() >= searchLimit;
        logCoverage(ids.size(), hits, end, limitReached);
        if (limitReached) {
            // Logdaki ayrıntı operatör içindir; arayüzde görünen metin kısa ve kaynaktan bağımsızdır.
            warnings = List.of("TRACE: Tempo arama sınırına (" + searchLimit
                    + ") ulaşıldı; pencerenin bir kısmı görülmemiş olabilir");
            log.warn("Tempo araması limite dayandı ({} trace, TEMPO_SEARCH_LIMIT={}): ilişkiler {} penceresinin "
                    + "bir örneğinden çıkarıldı, nadir yollar kaçabilir ve callCount gerçek hacmi yansıtmaz",
                    ids.size(), searchLimit, lookback);
        }
        List<TraceSpan> spans = new ArrayList<>();
        int missing = 0;
        for (String id : ids) {
            Optional<String> json = client.fetchTrace(id);
            if (json.isPresent()) {
                spans.addAll(OtlpTraceParser.parse(json.get()));
            } else {
                missing++;
            }
        }
        if (missing > 0) {
            log.warn("Tempo: {} trace arama ile okuma arasında bulunamadı (404), atlandı", missing);
        }
        List<RawRelation> relations = SpanRelationExtractor.extract(spans);
        log.info("Tempo: {} trace, {} span, {} ham ilişki ({} .. {})", ids.size() - missing, spans.size(),
                relations.size(), start, end);
        return relations;
    }

    /**
     * Turun gerçekte kapsadığı süreyi gösterir: sınır doluysa bu, pencereden kısa olabilir ve limitin
     * trace hızına göre ayarlanması gerekip gerekmediği buradan okunur.
     */
    private static void logCoverage(int count, List<TempoClient.SearchHit> hits, Instant end, boolean limitReached) {
        List<Instant> starts = hits.stream().map(TempoClient.SearchHit::startTime).filter(Objects::nonNull).toList();
        String newest = starts.stream().max(Instant::compareTo).map(t -> ageSeconds(t, end) + " sn önce").orElse("-");
        String oldest = starts.stream().min(Instant::compareTo).map(t -> ageSeconds(t, end) + " sn önce").orElse("-");
        log.info("Tempo araması: {} trace, en yeni {}, en eski {}, sınır doldu: {}", count, newest, oldest,
                limitReached ? "evet" : "hayır");
    }

    private static long ageSeconds(Instant time, Instant end) {
        return Duration.between(time, end).getSeconds();
    }

    @Override
    public List<String> warnings() {
        return warnings;
    }
}
