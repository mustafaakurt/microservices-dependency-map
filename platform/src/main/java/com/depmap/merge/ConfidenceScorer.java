package com.depmap.merge;

import java.time.Instant;
import java.util.Set;

import com.depmap.adapter.Source;

public final class ConfidenceScorer {

    public ConfidenceScorer(ConfidenceRules rules) {
    }

    public Confidence score(Set<Source> sources, Long callCount, Instant traceLastSeen, Instant now) {
        throw new UnsupportedOperationException("C4: henüz yazılmadı");
    }
}
