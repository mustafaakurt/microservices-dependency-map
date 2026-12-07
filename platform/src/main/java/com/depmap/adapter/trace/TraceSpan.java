package com.depmap.adapter.trace;

import java.util.Map;
import java.util.Objects;

/**
 * Tempo trace'inden çıkarılan sade span; yalnızca ilişki çıkarımı için gereken alanlar.
 *
 * @param traceId trace kimliği (Tempo'nun verdiği biçimde)
 * @param spanId span kimliği
 * @param parentSpanId üst span kimliği; kök span'de null
 * @param service OTel {@code service.name}
 * @param kind span türü
 * @param startNanos başlangıç, Unix epoch nanosaniye
 * @param endNanos bitiş, Unix epoch nanosaniye
 * @param statusError span durumu ERROR mu
 * @param attributes span öznitelikleri, değerler metin olarak
 */
public record TraceSpan(
        String traceId,
        String spanId,
        String parentSpanId,
        String service,
        Kind kind,
        long startNanos,
        long endNanos,
        boolean statusError,
        Map<String, String> attributes) {

    /** OTLP span türü. */
    public enum Kind {
        SERVER,
        CLIENT,
        PRODUCER,
        CONSUMER,
        INTERNAL,
        UNSPECIFIED
    }

    public TraceSpan {
        Objects.requireNonNull(traceId, "traceId");
        Objects.requireNonNull(spanId, "spanId");
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(kind, "kind");
        attributes = attributes == null ? Map.of() : Map.copyOf(attributes);
    }

    /** Öznitelik değeri; yoksa null. */
    public String attribute(String key) {
        return attributes.get(key);
    }

    public double durationMillis() {
        return (endNanos - startNanos) / 1_000_000.0;
    }
}
