package com.depmap.merge;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;

import com.depmap.adapter.RawRelation;

public final class MergeEngine {

    public MergeEngine(ConfidenceScorer scorer) {
    }

    public MergeResult merge(Collection<RawRelation> records, Map<String, String> aliases, Instant now) {
        throw new UnsupportedOperationException("C4: henüz yazılmadı");
    }
}
