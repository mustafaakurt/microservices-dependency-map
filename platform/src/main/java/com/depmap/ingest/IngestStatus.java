package com.depmap.ingest;

import com.depmap.adapter.Source;
import com.depmap.graph.GraphCounts;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * {@code GET /ingest/status} gövdesi (REST API Sözleşmesi, ingest bölümü). Değiştirilemez; her durum
 * değişikliği yeni bir nesnedir.
 *
 * @param lastRunAt son turun başladığı an; ilk tur bitene kadar null
 * @param windowDays TraceAdapter'ın Tempo sorgu penceresi, gün cinsinden (ondalıklı olabilir)
 * @param counts son başarılı yazımdan sonraki sayılar; ilk başarılı yazıma kadar null
 * @param graphReady en az bir yazım başarıyla tamamlandı mı
 */
public record IngestStatus(
        IngestState state,
        Instant lastRunAt,
        Long lastRunDurationMs,
        double windowDays,
        Map<Source, SourceState> sources,
        GraphCounts counts,
        List<String> warnings,
        boolean graphReady) {

    public IngestStatus {
        Objects.requireNonNull(state, "state");
        sources = Map.copyOf(sources);
        warnings = List.copyOf(warnings);
    }

    static IngestStatus initial(double windowDays) {
        return new IngestStatus(IngestState.IDLE, null, null, windowDays, Map.of(), null, List.of(), false);
    }
}
