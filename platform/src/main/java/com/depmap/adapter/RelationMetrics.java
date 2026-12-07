package com.depmap.adapter;

/**
 * İsteğe bağlı gözlem metrikleri. Statik ve manuel kaynaklar ölçüm yapmadığı için alanlar
 * null olabilir; null "ölçülmedi" demektir, sıfır değil.
 *
 * @param callCount çağrı sayısı
 * @param errorRate hata oranı, 0..1
 * @param p95Millis p95 gecikme, milisaniye
 */
public record RelationMetrics(Long callCount, Double errorRate, Double p95Millis) {

    public static final RelationMetrics NONE = new RelationMetrics(null, null, null);

    public RelationMetrics {
        if (callCount != null && callCount < 0) {
            throw new IllegalArgumentException("callCount negatif olamaz");
        }
        if (errorRate != null && (errorRate < 0.0 || errorRate > 1.0)) {
            throw new IllegalArgumentException("errorRate 0 ile 1 arasında olmalı");
        }
        if (p95Millis != null && p95Millis < 0.0) {
            throw new IllegalArgumentException("p95Millis negatif olamaz");
        }
    }
}
