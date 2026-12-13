package com.depmap.api.dto;

/** Servise gelen çağrıların metrikleri; trace yoksa alanlar null. */
public record CallMetricsView(Long callCount, Double errorRate, Double p95Ms) {
}
