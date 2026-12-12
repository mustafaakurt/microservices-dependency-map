package com.depmap.testsupport;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.Confidence;
import com.depmap.merge.ConfidenceRules;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.MergedEdge;

/**
 * {@code config/ground-truth.yaml} ilişkilerinden bellekte kurulan {@code DEPENDS_ON} grafı. Güvenler
 * Analiz Kuralları bölüm 2 ve 7'deki varsayılan puanlarla hesaplanır (D1, D2 ve D3 testleri ortak kullanır).
 */
public final class GroundTruthGraph {

    public static final int CERTAIN_THRESHOLD = 7;

    /** Kodda olup canlı trafikte görülmeyen transfer → notification kenarı (yalnızca STATIC). */
    public static final int HIDDEN_RELATION_ID = 9;

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");
    private static final ConfidenceRules RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, CERTAIN_THRESHOLD);

    private GroundTruthGraph() {
    }

    /** Ground truth'un tüm ilişkileri. */
    public static List<DerivedDependency> full() {
        return of(GroundTruth.relations());
    }

    /** Yalnızca STATIC kaynaklı gizli kenar (#9) olmadan. */
    public static List<DerivedDependency> withoutHiddenEdge() {
        return of(GroundTruth.relations().stream().filter(r -> r.id() != HIDDEN_RELATION_ID).toList());
    }

    /** Verilen ilişkilerden beklenen kaynaklarla, taze TRACE ve sıklık bonusu olmadan graf. */
    public static List<DerivedDependency> of(List<GroundTruth.Relation> relations) {
        ConfidenceScorer scorer = new ConfidenceScorer(RULES);
        List<MergedEdge> edges = relations.stream().map(r -> {
            Set<Source> sources = r.expectedSources().stream().map(Source::valueOf)
                    .collect(Collectors.toCollection(() -> EnumSet.noneOf(Source.class)));
            Instant traceLastSeen = sources.contains(Source.TRACE) ? NOW : null;
            Confidence confidence = scorer.score(sources, null, traceLastSeen, NOW);
            NodeRef to = r.type() == RelationType.CALLS ? NodeRef.service(r.to()) : NodeRef.topic(r.to());
            return new MergedEdge(r.type(), NodeRef.service(r.from()), to, sources, confidence.value(),
                    confidence.edgeClass(), RelationMetrics.NONE, NOW, NOW, traceLastSeen);
        }).toList();
        return new DependencyDeriver(CERTAIN_THRESHOLD).derive(edges);
    }
}
