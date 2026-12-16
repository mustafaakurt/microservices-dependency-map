package com.depmap.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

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
 * Etki analizi (Analiz Kuralları bölüm 3 ve 8). Graf {@code config/ground-truth.yaml} ilişkilerinden
 * bellekte kurulur; güvenler bölüm 2 ve 7'deki varsayılan puanlarla hesaplanır.
 */
class ImpactAnalyzerTest {

    private static final int CERTAIN_THRESHOLD = GroundTruthGraph.CERTAIN_THRESHOLD;
    private static final int DEFAULT_DEPTH = 5;

    private final ImpactAnalyzer analyzer = new ImpactAnalyzer(CERTAIN_THRESHOLD);

    static List<String> scenarios() {
        return GroundTruth.impactScenarios();
    }

    @ParameterizedTest
    @MethodSource("scenarios")
    void groundTruthScenarioMatchesServicesDistancesAndClasses(String changed) {
        ImpactResult result = analyzer.analyze(groundTruthGraph(), changed, DEFAULT_DEPTH);

        List<GroundTruth.ClassifiedImpact> actual = result.impacted().stream()
                .map(i -> new GroundTruth.ClassifiedImpact(i.service(), i.distance(), i.impactClass()))
                .toList();
        assertThat(actual).containsExactlyInAnyOrderElementsOf(GroundTruth.classifiedImpactOf(changed));
        assertThat(result.changed()).isEqualTo(changed);
        assertThat(result.truncated()).isFalse();
    }

    @Test
    void depthOneReturnsOnlyDirectDependentsAndIsTruncated() {
        ImpactResult result = analyzer.analyze(groundTruthGraph(), "account", 1);

        assertThat(result.impacted()).extracting(ImpactedService::service)
                .containsExactlyInAnyOrder("channel-api", "transfer", "customer");
        assertThat(result.impacted()).allSatisfy(i -> assertThat(i.distance()).isEqualTo(1));
        assertThat(result.depth()).isEqualTo(1);
        assertThat(result.truncated()).isTrue();
    }

    @Test
    void cycleTerminatesAndChangedServiceIsNotInItsOwnList() {
        // account ↔ customer döngüsü ve transfer → notification → ledger → transfer döngüsü.
        ImpactResult result = assertTimeoutPreemptively(Duration.ofSeconds(2),
                () -> analyzer.analyze(groundTruthGraph(), "account", 10));

        assertThat(result.impacted()).extracting(ImpactedService::service).doesNotContain("account");
        assertThat(result.impacted()).extracting(ImpactedService::service).doesNotHaveDuplicates();
    }

    @Test
    void impactThroughWeakEdgeIsPotential() {
        ImpactResult result = analyzer.analyze(groundTruthGraph(), "ledger", DEFAULT_DEPTH);

        ImpactedService transfer = find(result, "transfer");
        assertThat(transfer.impactClass()).isEqualTo(EdgeClass.POTANSIYEL);
        assertThat(transfer.strength()).isEqualTo(3);
        assertThat(transfer.path()).containsExactly("transfer", "notification", "ledger");
    }

    @Test
    void strongestPathIsReportedWhenReachedByMultiplePaths() {
        // b, a'yı zayıf bir kenarla doğrudan; c üzerinden güçlü kenarlarla dolaylı çağırır.
        List<DerivedDependency> graph = List.of(
                dependency("b", "a", 3),
                dependency("c", "a", 8),
                dependency("b", "c", 8));

        ImpactedService b = find(analyzer.analyze(graph, "a", DEFAULT_DEPTH), "b");

        assertThat(b.distance()).isEqualTo(1);
        assertThat(b.strength()).isEqualTo(8);
        assertThat(b.impactClass()).isEqualTo(EdgeClass.KESIN);
        assertThat(b.path()).containsExactly("b", "c", "a");
    }

    @Test
    void strengthUsesOnlyPathsWithinDepthLimit() {
        List<DerivedDependency> graph = List.of(
                dependency("b", "a", 3),
                dependency("c", "a", 8),
                dependency("b", "c", 8));

        ImpactResult result = analyzer.analyze(graph, "a", 1);

        ImpactedService b = find(result, "b");
        assertThat(b.strength()).isEqualTo(3);
        assertThat(b.impactClass()).isEqualTo(EdgeClass.POTANSIYEL);
        assertThat(b.path()).containsExactly("b", "a");
        // Sınırın ötesinde listeye girmemiş servis yok.
        assertThat(result.truncated()).isFalse();
    }

    @Test
    void impactedListIsOrderedByDistanceThenServiceName() {
        ImpactResult result = analyzer.analyze(groundTruthGraph(), "account", DEFAULT_DEPTH);

        assertThat(result.impacted()).extracting(ImpactedService::service)
                .containsExactly("channel-api", "customer", "transfer", "fraud", "ledger", "notification");
    }

    @Test
    void pathRunsFromImpactedToChanged() {
        ImpactResult result = analyzer.analyze(groundTruthGraph(), "account", DEFAULT_DEPTH);

        assertThat(find(result, "fraud").path()).containsExactly("fraud", "customer", "account");
        assertThat(find(result, "notification").path()).containsExactly("notification", "ledger", "transfer", "account");
    }

    @Test
    void withoutHiddenStaticEdgeCertainImpactsStayAndLedgerHasNoPotential() {
        List<DerivedDependency> graph = GroundTruthGraph.withoutHiddenEdge();

        assertThat(certainServices(analyzer.analyze(graph, "account", DEFAULT_DEPTH)))
                .isEqualTo(expectedCertain("account"));
        assertThat(certainServices(analyzer.analyze(graph, "customer", DEFAULT_DEPTH)))
                .isEqualTo(expectedCertain("customer"));
        assertThat(certainServices(analyzer.analyze(graph, "transfer", DEFAULT_DEPTH)))
                .isEqualTo(expectedCertain("transfer"));

        ImpactResult ledger = analyzer.analyze(graph, "ledger", DEFAULT_DEPTH);
        assertThat(ledger.impacted()).extracting(ImpactedService::service).containsExactly("notification");
        assertThat(ledger.impacted()).noneMatch(i -> i.impactClass() == EdgeClass.POTANSIYEL);
    }

    @Test
    void unknownServiceIsRejected() {
        assertThatThrownBy(() -> analyzer.analyze(groundTruthGraph(), "olmayan-servis", DEFAULT_DEPTH))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void depthBelowOneIsRejected() {
        assertThatThrownBy(() -> analyzer.analyze(groundTruthGraph(), "account", 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static List<DerivedDependency> groundTruthGraph() {
        return GroundTruthGraph.full();
    }


    @Test
    void endpointLevelReplacesIncomingEdgesWithCallerConfidences() {
        // s'ye a (9) ve b (9) bağımlı; endpoint'i yalnızca a, 5 güvenle çağırır. c, a'ya; d, b'ye bağımlı.
        List<DerivedDependency> graph = List.of(dependency("a", "s", 9), dependency("b", "s", 9),
                dependency("c", "a", 8), dependency("d", "b", 9), dependency("s", "a", 9));

        ImpactResult result = analyzer.analyzeEndpoint(graph, "s", Map.of("a", 5, "s", 9), DEFAULT_DEPTH);

        assertThat(result.impacted()).extracting(ImpactedService::service).containsExactly("a", "c");
        assertThat(find(result, "a").strength()).isEqualTo(5);
        assertThat(find(result, "a").impactClass()).isEqualTo(EdgeClass.POTANSIYEL);
        assertThat(find(result, "c").path()).containsExactly("c", "a", "s");
        assertThat(find(result, "c").strength()).isEqualTo(5);
        assertThatThrownBy(() -> analyzer.analyzeEndpoint(graph, "s", Map.of(), DEFAULT_DEPTH))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static DerivedDependency dependency(String from, String to, int confidence) {
        EdgeClass edgeClass = confidence >= CERTAIN_THRESHOLD ? EdgeClass.KESIN : EdgeClass.POTANSIYEL;
        return new DerivedDependency(from, to, RelationType.CALLS, confidence, edgeClass,
                EnumSet.of(Source.TRACE), List.of());
    }

    private static ImpactedService find(ImpactResult result, String service) {
        return result.impacted().stream().filter(i -> i.service().equals(service)).findFirst()
                .orElseThrow(() -> new AssertionError("etkilenenlerde yok: " + service));
    }

    private static Set<String> certainServices(ImpactResult result) {
        return result.impacted().stream().filter(i -> i.impactClass() == EdgeClass.KESIN)
                .map(ImpactedService::service).collect(Collectors.toSet());
    }

    private static Set<String> expectedCertain(String changed) {
        return GroundTruth.classifiedImpactOf(changed).stream().filter(i -> i.impactClass() == EdgeClass.KESIN)
                .map(GroundTruth.ClassifiedImpact::service).collect(Collectors.toSet());
    }
}
