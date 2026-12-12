package com.depmap.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Instant;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.Confidence;
import com.depmap.merge.ConfidenceRules;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import com.depmap.merge.MergedEdge;
import com.depmap.testsupport.GroundTruth;

/**
 * Graf ölçümleri (Analiz Kuralları bölüm 4, 6 ve 8). Graf {@code config/ground-truth.yaml}
 * ilişkilerinden bellekte kurulur; güvenler bölüm 2 ve 7'deki varsayılan puanlarla hesaplanır.
 */
class GraphMetricsCalculatorTest {

    private static final int CERTAIN_THRESHOLD = 7;
    private static final int DEFAULT_DEPTH = 5;
    private static final double SPOF_IMPACT_RATIO = 0.70;
    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");
    private static final ConfidenceRules RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, CERTAIN_THRESHOLD);

    /** Kodda olup canlı trafikte görülmeyen transfer → notification kenarı (yalnızca STATIC). */
    private static final int HIDDEN_RELATION_ID = 9;

    private final GraphMetricsCalculator calculator =
            new GraphMetricsCalculator(CERTAIN_THRESHOLD, SPOF_IMPACT_RATIO, DEFAULT_DEPTH);

    // --- SCC ---

    @Test
    void cyclesMatchGroundTruthIncludingPotentialEdges() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(asSets(metrics.cycles())).containsExactlyInAnyOrderElementsOf(GroundTruth.cycles());
    }

    @Test
    void withoutHiddenEdgeOnlyAccountCustomerCycleRemains() {
        GraphMetrics metrics = calculator.calculate(graphWithoutHiddenEdge(), Map.of());

        assertThat(asSets(metrics.cycles())).containsExactly(Set.of("account", "customer"));
    }

    @Test
    void cycleMembersAreSortedAlphabetically() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(metrics.cycles()).allSatisfy(c -> assertThat(c).isSorted());
    }

    // --- inCycle ---

    @Test
    void inCycleMarksFiveServicesWithHiddenEdge() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(servicesWhere(metrics, ServiceMetrics::inCycle))
                .containsExactlyInAnyOrder("account", "customer", "transfer", "notification", "ledger");
    }

    @Test
    void inCycleMarksOnlyAccountAndCustomerWithoutHiddenEdge() {
        GraphMetrics metrics = calculator.calculate(graphWithoutHiddenEdge(), Map.of());

        assertThat(servicesWhere(metrics, ServiceMetrics::inCycle)).containsExactlyInAnyOrder("account", "customer");
    }

    // --- SPOF ---

    @Test
    void spofCandidatesAreAccountAndCustomerOnly() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(servicesWhere(metrics, ServiceMetrics::spofCandidate))
                .containsExactlyInAnyOrder("account", "customer");
        assertThat(of(metrics, "fraud").spofCandidate()).isFalse();
    }

    // --- Fan-in / fan-out ---

    @Test
    void fanInCountsDirectCertainDependents() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(of(metrics, "account").fanIn()).isEqualTo(3);
        assertThat(of(metrics, "customer").fanIn()).isEqualTo(3);
        assertThat(of(metrics, "transfer").fanIn()).isEqualTo(2);
    }

    @Test
    void fanOutCountsOnlyDirectCertainDependencies() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(of(metrics, "transfer").fanOut()).as("potansiyel #9 sayılmaz").isEqualTo(2);
        assertThat(of(metrics, "channel-api").fanOut()).isEqualTo(3);
        assertThat(of(metrics, "ledger").fanOut()).isEqualTo(2);
        assertThat(of(metrics, "core-banking").fanOut()).isZero();
    }

    // --- Etki sayıları ---

    static List<String> scenarios() {
        return GroundTruth.impactScenarios();
    }

    @ParameterizedTest
    @MethodSource("scenarios")
    void impactCountsMatchGroundTruth(String service) {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());
        List<GroundTruth.ClassifiedImpact> expected = GroundTruth.classifiedImpactOf(service);

        assertThat(of(metrics, service).certainImpact())
                .isEqualTo(expected.stream().filter(i -> i.impactClass() == EdgeClass.KESIN).count());
        assertThat(of(metrics, service).potentialImpact())
                .isEqualTo(expected.stream().filter(i -> i.impactClass() == EdgeClass.POTANSIYEL).count());
    }

    @Test
    void certainImpactOfKeyServices() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(of(metrics, "account").certainImpact()).isEqualTo(6);
        assertThat(of(metrics, "customer").certainImpact()).isEqualTo(6);
        assertThat(of(metrics, "transfer").certainImpact()).isEqualTo(3);
    }

    // --- Betweenness ---

    @Test
    void betweennessIsZeroForPureSourceAndPureSink() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(of(metrics, "channel-api").betweenness()).as("kimse bağımlı değil").isZero();
        assertThat(of(metrics, "core-banking").betweenness()).as("hiçbir yere bağımlı değil").isZero();
    }

    @Test
    void betweennessOfChainMiddleIsPositive() {
        GraphMetrics metrics = calculator.calculate(
                List.of(dependency("a", "b", 8), dependency("b", "c", 8)), Map.of());

        assertThat(of(metrics, "b").betweenness()).isCloseTo(1.0, within(1e-9));
        assertThat(of(metrics, "a").betweenness()).isZero();
        assertThat(of(metrics, "c").betweenness()).isZero();
    }

    @Test
    void betweennessIsDirected() {
        // Yönsüz sayılsaydı a - b - c yolunun ortasındaki b 1 alırdı; yönlü grafta a ile c arasında yol yok.
        GraphMetrics metrics = calculator.calculate(
                List.of(dependency("a", "b", 8), dependency("c", "b", 8)), Map.of());

        assertThat(of(metrics, "b").betweenness()).isZero();
    }

    @Test
    void betweennessIgnoresPotentialEdges() {
        GraphMetrics metrics = calculator.calculate(
                List.of(dependency("a", "b", 8), dependency("b", "c", 3)), Map.of());

        assertThat(of(metrics, "b").betweenness()).isZero();
    }

    // --- Çağrı hacmi ---

    @Test
    void callVolumeComesFromGivenTableAndDefaultsToZero() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(),
                Map.of("account", 120L, "customer", 40L, "olmayan-servis", 5L));

        assertThat(of(metrics, "account").callVolume()).isEqualTo(120L);
        assertThat(of(metrics, "customer").callVolume()).isEqualTo(40L);
        assertThat(of(metrics, "transfer").callVolume()).isZero();
        assertThat(metrics.services()).extracting(ServiceMetrics::service).doesNotContain("olmayan-servis");
    }

    // --- Sıralama ---

    @Test
    void servicesAreAllGraphServicesSortedByName() {
        GraphMetrics metrics = calculator.calculate(groundTruthGraph(), Map.of());

        assertThat(metrics.services()).extracting(ServiceMetrics::service).containsExactly(
                "account", "channel-api", "core-banking", "customer", "fraud", "ledger", "notification", "transfer");
    }

    // --- Yardımcılar ---

    private static List<DerivedDependency> groundTruthGraph() {
        return graphOf(GroundTruth.relations());
    }

    private static List<DerivedDependency> graphWithoutHiddenEdge() {
        return graphOf(GroundTruth.relations().stream().filter(r -> r.id() != HIDDEN_RELATION_ID).toList());
    }

    /** Ground truth ilişkilerinden beklenen kaynaklarla, taze TRACE ve sıklık bonusu olmadan graf. */
    private static List<DerivedDependency> graphOf(List<GroundTruth.Relation> relations) {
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

    private static DerivedDependency dependency(String from, String to, int confidence) {
        EdgeClass edgeClass = confidence >= CERTAIN_THRESHOLD ? EdgeClass.KESIN : EdgeClass.POTANSIYEL;
        return new DerivedDependency(from, to, RelationType.CALLS, confidence, edgeClass,
                EnumSet.of(Source.TRACE), List.of());
    }

    private static ServiceMetrics of(GraphMetrics metrics, String service) {
        return metrics.services().stream().filter(s -> s.service().equals(service)).findFirst()
                .orElseThrow(() -> new AssertionError("ölçümlerde yok: " + service));
    }

    private static List<String> servicesWhere(GraphMetrics metrics, Predicate<ServiceMetrics> p) {
        return metrics.services().stream().filter(p).map(ServiceMetrics::service).toList();
    }

    private static List<Set<String>> asSets(List<List<String>> cycles) {
        return cycles.stream().map(c -> (Set<String>) new HashSet<>(c)).toList();
    }
}
