package com.depmap.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.GroundTruthGraph;

/**
 * Graf ölçümleri (Analiz Kuralları bölüm 4, 6 ve 8). Graf {@code config/ground-truth.yaml}
 * ilişkilerinden bellekte kurulur; güvenler bölüm 2 ve 7'deki varsayılan puanlarla hesaplanır.
 */
class GraphMetricsCalculatorTest {

    private static final int CERTAIN_THRESHOLD = GroundTruthGraph.CERTAIN_THRESHOLD;
    private static final int DEFAULT_DEPTH = 5;
    private static final double SPOF_IMPACT_RATIO = 0.70;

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

    // --- Kenarsız servis (Analiz Kuralları bölüm 5: katalogdaki her servis ölçülür) ---

    @Test
    void serviceWithoutEdgesIsMeasuredWithZeroValues() {
        GraphMetrics metrics = calculator.calculate(withIsolated(), groundTruthGraph(), Map.of("isolated", 0L));

        ServiceMetrics isolated = of(metrics, "isolated");
        assertThat(isolated.fanIn()).isZero();
        assertThat(isolated.fanOut()).isZero();
        assertThat(isolated.betweenness()).isZero();
        assertThat(isolated.callVolume()).isZero();
        assertThat(isolated.certainImpact()).isZero();
        assertThat(isolated.potentialImpact()).isZero();
        assertThat(isolated.inCycle()).isFalse();
        assertThat(isolated.spofCandidate()).isFalse();
        assertThat(metrics.services()).hasSize(9);
    }

    @Test
    void serviceWithoutEdgesCountsInNForSpofRatio() {
        // N − 1 = 8: account'un kesin etkisi 6, 6 / 8 = 0,75 ≥ 0,70; hâlâ SPOF adayı.
        // Eşik 0,80 olsaydı 6 / 7 = 0,857 ile aday, 6 / 8 = 0,75 ile değil: kenarsız servis N'ye girer.
        GraphMetrics metrics = new GraphMetricsCalculator(CERTAIN_THRESHOLD, 0.80, DEFAULT_DEPTH)
                .calculate(withIsolated(), groundTruthGraph(), Map.of());

        assertThat(of(metrics, "account").spofCandidate()).isFalse();
    }

    @Test
    void servicesIncludeEdgeEndpointsMissingFromGivenList() {
        GraphMetrics metrics = calculator.calculate(List.of("isolated"), groundTruthGraph(), Map.of());

        assertThat(metrics.services()).extracting(ServiceMetrics::service).contains("account", "isolated")
                .hasSize(9);
    }

    // --- Yardımcılar ---

    private static List<String> withIsolated() {
        return List.of("account", "channel-api", "core-banking", "customer", "fraud", "isolated", "ledger",
                "notification", "transfer");
    }

    private static List<DerivedDependency> groundTruthGraph() {
        return GroundTruthGraph.full();
    }

    private static List<DerivedDependency> graphWithoutHiddenEdge() {
        return GroundTruthGraph.withoutHiddenEdge();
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
