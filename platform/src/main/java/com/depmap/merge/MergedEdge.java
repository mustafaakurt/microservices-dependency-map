package com.depmap.merge;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;

/**
 * Birleştirilmiş, tekil kenar (Mimari bölüm 3, kenar özellikleri). Uçlar kanoniktir.
 *
 * @param sources kenarı doğrulayan kaynaklar; sırası sabittir (TRACE, STATIC, MANUAL)
 * @param metrics yalnızca TRACE kayıtlarından; TRACE yoksa {@link RelationMetrics#NONE}
 * @param firstSeen tüm kayıtların en eski gözlemi
 * @param lastSeen tüm kayıtların en yeni gözlemi (STATIC tarama anı dahil)
 * @param traceLastSeen yalnızca TRACE kayıtlarının en yeni gözlemi; bayatlık buna bakar. TRACE yoksa null
 */
public record MergedEdge(RelationType type, NodeRef from, NodeRef to, Set<Source> sources, int confidence,
        EdgeClass edgeClass, RelationMetrics metrics, Instant firstSeen, Instant lastSeen, Instant traceLastSeen) {

    public MergedEdge {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(edgeClass, "edgeClass");
        Objects.requireNonNull(metrics, "metrics");
        Objects.requireNonNull(firstSeen, "firstSeen");
        Objects.requireNonNull(lastSeen, "lastSeen");
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("sources boş olamaz");
        }
        sources = Collections.unmodifiableSet(EnumSet.copyOf(sources));
    }
}
