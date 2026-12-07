package com.depmap.merge;

public record ConfidenceRules(int traceScore, int manualScore, int staticScore, int staleTraceScore,
        long frequencyThreshold, int staleDays, int certainThreshold) {
}
