package com.depmap.adapter;

import java.time.Instant;
import java.util.Objects;

/**
 * Bir adapter'ın ürettiği ham ilişki kaydı (Mimari bölüm 5). Çekirdek yalnızca bu biçimi tanır.
 *
 * @param type ilişki türü
 * @param from ham kaynak uç
 * @param to ham hedef uç
 * @param source kaydı üreten kaynak
 * @param observedAt gözlem zamanı (statik için tarama zamanı)
 * @param metrics isteğe bağlı metrikler; verilmezse {@link RelationMetrics#NONE}
 */
public record RawRelation(
        RelationType type,
        NodeRef from,
        NodeRef to,
        Source source,
        Instant observedAt,
        RelationMetrics metrics) {

    public RawRelation {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(observedAt, "observedAt");
        if (metrics == null) {
            metrics = RelationMetrics.NONE;
        }
    }

    public RawRelation(RelationType type, NodeRef from, NodeRef to, Source source, Instant observedAt) {
        this(type, from, to, source, observedAt, RelationMetrics.NONE);
    }
}
