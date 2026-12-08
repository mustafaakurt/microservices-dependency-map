package com.depmap.graph;

/**
 * Graftaki sayılar (REST API Sözleşmesi, ingest bölümü). {@code edges} yalnızca CALLS, PUBLISHES ve
 * CONSUMES kenarlarıdır; ground truth ile karşılaştırılabilsin diye EXPOSES ve CALLS_ENDPOINT sayılmaz.
 */
public record GraphCounts(long services, long edges, long dependsOn) {
}
