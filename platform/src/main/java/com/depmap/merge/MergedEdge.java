package com.depmap.merge;

import java.time.Instant;
import java.util.Set;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;

public record MergedEdge(RelationType type, NodeRef from, NodeRef to, Set<Source> sources, int confidence,
        EdgeClass edgeClass, RelationMetrics metrics, Instant firstSeen, Instant lastSeen, Instant traceLastSeen) {
}
