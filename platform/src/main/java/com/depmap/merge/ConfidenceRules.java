package com.depmap.merge;

/**
 * Güven skoru kuralları (Analiz Kuralları bölüm 2 ve 7). Değerler konfigürasyondan gelir; kodda
 * varsayılan yoktur.
 *
 * @param traceScore taze TRACE kaynağının puanı
 * @param manualScore MANUAL kaynağının puanı
 * @param staticScore STATIC kaynağının puanı
 * @param staleTraceScore son gözlemi {@code staleDays}'ten eski TRACE kaynağının puanı
 * @param frequencyThreshold sıklık bonusu için gereken en az çağrı sayısı
 * @param staleDays TRACE'in bayat sayılması için geçmesi gereken gün
 * @param certainThreshold güven bu değere ulaşırsa kenar KESIN
 */
public record ConfidenceRules(int traceScore, int manualScore, int staticScore, int staleTraceScore,
        long frequencyThreshold, int staleDays, int certainThreshold) {

    public ConfidenceRules {
        requireScore(traceScore, "traceScore");
        requireScore(manualScore, "manualScore");
        requireScore(staticScore, "staticScore");
        requireScore(staleTraceScore, "staleTraceScore");
        requireScore(certainThreshold, "certainThreshold");
        if (frequencyThreshold < 1) {
            throw new IllegalArgumentException("frequencyThreshold en az 1 olmalı: " + frequencyThreshold);
        }
        if (staleDays < 1) {
            throw new IllegalArgumentException("staleDays en az 1 olmalı: " + staleDays);
        }
    }

    private static void requireScore(int value, String name) {
        if (value < 1 || value > ConfidenceScorer.MAX_CONFIDENCE) {
            throw new IllegalArgumentException(name + " 1-10 arasında olmalı: " + value);
        }
    }
}
