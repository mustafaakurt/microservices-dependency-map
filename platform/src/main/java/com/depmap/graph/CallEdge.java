package com.depmap.graph;

import com.depmap.adapter.RelationMetrics;
import java.time.Instant;
import java.util.Objects;

/**
 * Servisten servise CALLS kenarı ve ölçümleri.
 *
 * @param metrics trace ölçümü; yalnızca STATIC veya MANUAL kaynaklı kenarda alanlar null
 * @param lastSeen kenarın trace'te son görüldüğü an; trace'siz kenarda null
 */
public record CallEdge(String from, String to, RelationMetrics metrics, Instant lastSeen) {

    public CallEdge {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(metrics, "metrics");
    }
}
