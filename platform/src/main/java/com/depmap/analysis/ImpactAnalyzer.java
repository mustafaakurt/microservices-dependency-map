package com.depmap.analysis;

import java.util.Collection;

import com.depmap.merge.DerivedDependency;

public class ImpactAnalyzer {

    private final int certainThreshold;

    public ImpactAnalyzer(int certainThreshold) {
        this.certainThreshold = certainThreshold;
    }

    public ImpactResult analyze(Collection<DerivedDependency> dependencies, String changed, int depth) {
        throw new UnsupportedOperationException("henüz yazılmadı");
    }
}
