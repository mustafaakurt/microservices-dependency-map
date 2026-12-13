package com.depmap.ingest;

import com.depmap.adapter.Source;
import com.depmap.graph.GraphCounts;
import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * {@code GET /ingest/status} gövdesi (REST API Sözleşmesi, ingest bölümü). Değiştirilemez; her durum
 * değişikliği yeni bir nesnedir.
 *
 * @param lastRunAt son turun başladığı an; ilk tur bitene kadar null
 * @param windowMinutes TraceAdapter'ın Tempo sorgu penceresi, dakika cinsinden
 * @param counts son başarılı yazımdan sonraki sayılar; ilk başarılı yazıma kadar null
 * @param graphReady en az bir yazım başarıyla tamamlandı mı
 */
public record IngestStatus(
        IngestState state,
        Instant lastRunAt,
        Long lastRunDurationMs,
        long windowMinutes,
        Map<Source, SourceState> sources,
        GraphCounts counts,
        List<String> warnings,
        boolean graphReady) {

    public IngestStatus {
        Objects.requireNonNull(state, "state");
        // Enum sırası (TRACE, STATIC, MANUAL) korunsun: JSON çıktısı ve örnek dosyalar kararlı kalır.
        Map<Source, SourceState> ordered = new EnumMap<>(Source.class);
        ordered.putAll(sources);
        sources = Collections.unmodifiableMap(ordered);
        warnings = List.copyOf(warnings);
    }

    static IngestStatus initial(long windowMinutes, List<String> warnings) {
        return new IngestStatus(IngestState.IDLE, null, null, windowMinutes, Map.of(), null, warnings, false);
    }
}
