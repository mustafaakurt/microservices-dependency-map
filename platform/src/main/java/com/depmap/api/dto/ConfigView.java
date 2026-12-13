package com.depmap.api.dto;

/**
 * {@code GET /config}: geçerli analiz parametreleri (salt okunur). Biçim API sözleşmesi bölüm 3'tedir.
 */
public record ConfigView(Analysis analysis, Confidence confidence, Risk risk, Catalog catalog) {

    /** @param maxDepth istek başına izin verilen en büyük derinlik */
    public record Analysis(int defaultDepth, int maxDepth, int certainThreshold, double spofImpactRatio) {
    }

    public record Confidence(int traceScore, int manualScore, int staticScore, int staleTraceScore,
            long frequencyThreshold, int staleDays) {
    }

    public record Risk(Weights weights, Levels levels, TierFactors tierFactors) {
    }

    public record Weights(int impact, int tier, int fanIn, int betweenness, int callVolume) {
    }

    public record Levels(double high, double medium) {
    }

    public record TierFactors(double tier1, double tier2, double tier3) {
    }

    public record Catalog(int defaultTier) {
    }
}
