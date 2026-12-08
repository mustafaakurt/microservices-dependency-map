package com.depmap.merge;

import static com.depmap.adapter.Source.MANUAL;
import static com.depmap.adapter.Source.STATIC;
import static com.depmap.adapter.Source.TRACE;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;

/** Mimari bölüm 4 (kimlik eşleme, tekilleştirme, endpoint eşleme) ve Analiz Kuralları bölüm 2 ve 8. */
class MergeEngineTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Instant SCAN = NOW.minus(Duration.ofMinutes(5));
    private static final Instant SEEN = NOW.minus(Duration.ofMinutes(2));
    private static final Map<String, String> ALIASES = Map.of("account-service", "account");

    private final MergeEngine engine = new MergeEngine(new ConfidenceScorer(ConfidenceScorerTest.DOC_RULES));

    private static RawRelation calls(String from, String to, Source source, Instant at) {
        return new RawRelation(RelationType.CALLS, NodeRef.service(from), NodeRef.service(to), source, at);
    }

    private static RawRelation tracedCalls(String from, String to, Instant at, RelationMetrics metrics) {
        return new RawRelation(RelationType.CALLS, NodeRef.service(from), NodeRef.service(to), TRACE, at, metrics);
    }

    private MergeResult merge(List<RawRelation> records) {
        return engine.merge(records, ALIASES, NOW);
    }

    private static MergedEdge only(MergeResult result) {
        assertThat(result.edges()).hasSize(1);
        return result.edges().get(0);
    }

    // --- Kabul: alias eşlemesi ---

    @Test
    void aliasCollapsesAccountServiceAndAccountToOneNode() {
        MergeResult result = merge(List.of(
                calls("transfer", "account-service", STATIC, SCAN),
                calls("transfer", "account", TRACE, SEEN)));

        MergedEdge edge = only(result);
        assertThat(edge.from()).isEqualTo(NodeRef.service("transfer"));
        assertThat(edge.to()).isEqualTo(NodeRef.service("account"));
        assertThat(edge.sources()).containsExactly(TRACE, STATIC);
    }

    @Test
    void aliasResolvedOnBothEnds() {
        MergedEdge edge = only(merge(List.of(calls("account-service", "customer", STATIC, SCAN))));
        assertThat(edge.from()).isEqualTo(NodeRef.service("account"));
    }

    @Test
    void aliasDoesNotTouchTopics() {
        RawRelation publishes = new RawRelation(RelationType.PUBLISHES, NodeRef.service("account-service"),
                NodeRef.topic("kafka:transfer.completed"), STATIC, SCAN);
        MergedEdge edge = only(merge(List.of(publishes)));
        assertThat(edge.from()).isEqualTo(NodeRef.service("account"));
        assertThat(edge.to()).isEqualTo(NodeRef.topic("kafka:transfer.completed"));
    }

    // --- Kabul: endpoint şablonu ---

    @Test
    void feignPathAndHttpRouteMeetOnSameEndpointEdge() {
        RawRelation fromFeign = new RawRelation(RelationType.CALLS_ENDPOINT, NodeRef.service("transfer"),
                NodeRef.endpoint("account-service GET /accounts/{accountId}/"), STATIC, SCAN);
        RawRelation fromTrace = new RawRelation(RelationType.CALLS_ENDPOINT, NodeRef.service("transfer"),
                NodeRef.endpoint("account GET /accounts/{id}"), TRACE, SEEN, new RelationMetrics(5L, 0.0, 12.0));

        MergedEdge edge = only(merge(List.of(fromFeign, fromTrace)));
        assertThat(edge.to()).isEqualTo(NodeRef.endpoint("account GET /accounts/{id}"));
        assertThat(edge.sources()).containsExactly(TRACE, STATIC);
        assertThat(edge.confidence()).isEqualTo(8);
    }

    // --- Kabul: STATIC + TRACE aynı kenarda ---

    @Test
    void staticAndTraceMergeIntoOneEdge() {
        MergedEdge edge = only(merge(List.of(
                calls("transfer", "fraud", STATIC, SCAN),
                tracedCalls("transfer", "fraud", SEEN, new RelationMetrics(20L, 0.0, 30.0)))));

        assertThat(edge.type()).isEqualTo(RelationType.CALLS);
        assertThat(edge.sources()).containsExactly(TRACE, STATIC);
        assertThat(edge.confidence()).isEqualTo(8);
        assertThat(edge.edgeClass()).isEqualTo(EdgeClass.KESIN);
    }

    @Test
    void differentTypesStaySeparate() {
        MergeResult result = merge(List.of(
                new RawRelation(RelationType.PUBLISHES, NodeRef.service("transfer"),
                        NodeRef.topic("kafka:transfer.completed"), STATIC, SCAN),
                new RawRelation(RelationType.CONSUMES, NodeRef.service("transfer"),
                        NodeRef.topic("kafka:transfer.completed"), STATIC, SCAN)));
        assertThat(result.edges()).hasSize(2);
    }

    // --- Bölüm 8 güven vakaları ---

    @Test
    void case9StaticOnlyIsThreeThenEightWithTrace() {
        RawRelation staticOnly = calls("transfer", "notification", STATIC, SCAN);

        MergedEdge before = only(merge(List.of(staticOnly)));
        assertThat(before.confidence()).isEqualTo(3);
        assertThat(before.edgeClass()).isEqualTo(EdgeClass.POTANSIYEL);

        MergedEdge after = only(merge(List.of(staticOnly,
                tracedCalls("transfer", "notification", SEEN, new RelationMetrics(1L, 0.0, 40.0)))));
        assertThat(after.confidence()).isEqualTo(8);
        assertThat(after.edgeClass()).isEqualTo(EdgeClass.KESIN);
    }

    @Test
    void case14ManualOnlyIsSevenCertain() {
        MergedEdge edge = only(merge(List.of(calls("ledger", "core-banking", MANUAL, SCAN))));
        assertThat(edge.confidence()).isEqualTo(7);
        assertThat(edge.edgeClass()).isEqualTo(EdgeClass.KESIN);
    }

    @Test
    void traceSeenEightDaysAgoIsFourPotential() {
        MergedEdge edge = only(merge(List.of(
                tracedCalls("transfer", "account", NOW.minus(Duration.ofDays(8)), new RelationMetrics(3L, 0.0, 10.0)))));
        assertThat(edge.confidence()).isEqualTo(4);
        assertThat(edge.edgeClass()).isEqualTo(EdgeClass.POTANSIYEL);
    }

    // --- Bayatlık yalnızca TRACE kayıtlarına bakar ---

    @Test
    void oldTraceWithFreshStaticIsFivePotential() {
        // Taze STATIC tarama anı genel lastSeen'i günceller; bayatlık buna değil TRACE'in son gözlemine bakar.
        Instant oldTrace = NOW.minus(Duration.ofDays(8));
        MergedEdge edge = only(merge(List.of(
                tracedCalls("transfer", "account", oldTrace, new RelationMetrics(3L, 0.0, 10.0)),
                calls("transfer", "account", STATIC, SCAN))));

        assertThat(edge.confidence()).isEqualTo(5);
        assertThat(edge.edgeClass()).isEqualTo(EdgeClass.POTANSIYEL);
        assertThat(edge.lastSeen()).isEqualTo(SCAN);
        assertThat(edge.traceLastSeen()).isEqualTo(oldTrace);
    }

    @Test
    void newestTraceDecidesStaleness() {
        MergedEdge edge = only(merge(List.of(
                tracedCalls("transfer", "account", NOW.minus(Duration.ofDays(9)), new RelationMetrics(3L, 0.0, 10.0)),
                tracedCalls("transfer", "account", SEEN, new RelationMetrics(3L, 0.0, 10.0)))));
        assertThat(edge.confidence()).isEqualTo(7);
        assertThat(edge.traceLastSeen()).isEqualTo(SEEN);
    }

    // --- Sıklık bonusu ---

    @Test
    void frequentTraceOnlyIsEight() {
        MergedEdge edge = only(merge(List.of(
                tracedCalls("channel-api", "account", SEEN, new RelationMetrics(100L, 0.0, 10.0)))));
        assertThat(edge.confidence()).isEqualTo(8);
    }

    @Test
    void callCountsOfTraceRecordsAreSummedForBonus() {
        MergedEdge edge = only(merge(List.of(
                tracedCalls("channel-api", "account", SEEN, new RelationMetrics(60L, 0.0, 10.0)),
                tracedCalls("channel-api", "account", SEEN, new RelationMetrics(40L, 0.0, 10.0)),
                calls("channel-api", "account", STATIC, SCAN))));
        assertThat(edge.metrics().callCount()).isEqualTo(100L);
        assertThat(edge.confidence()).isEqualTo(9);
    }

    // --- Metrik ve zaman birleştirme ---

    @Test
    void traceMetricsCombined() {
        MergedEdge edge = only(merge(List.of(
                tracedCalls("transfer", "fraud", SEEN, new RelationMetrics(30L, 0.10, 50.0)),
                tracedCalls("transfer", "fraud", SEEN, new RelationMetrics(10L, 0.50, 80.0)))));

        assertThat(edge.metrics().callCount()).isEqualTo(40L);
        // Çağrı sayısıyla ağırlıklı ortalama: (30*0.10 + 10*0.50) / 40 = 0.20
        assertThat(edge.metrics().errorRate()).isCloseTo(0.20, org.assertj.core.data.Offset.offset(1e-9));
        // Yüzdelikler birleştirilemez; en kötü p95 tutulur.
        assertThat(edge.metrics().p95Millis()).isEqualTo(80.0);
    }

    @Test
    void edgesWithoutTraceHaveNoMetrics() {
        MergedEdge edge = only(merge(List.of(calls("transfer", "notification", STATIC, SCAN))));
        assertThat(edge.metrics()).isEqualTo(RelationMetrics.NONE);
        assertThat(edge.traceLastSeen()).isNull();
    }

    @Test
    void firstAndLastSeenSpanAllRecords() {
        Instant early = NOW.minus(Duration.ofDays(2));
        MergedEdge edge = only(merge(List.of(
                calls("transfer", "fraud", MANUAL, early),
                calls("transfer", "fraud", STATIC, SCAN),
                tracedCalls("transfer", "fraud", SEEN, new RelationMetrics(1L, 0.0, 1.0)))));
        assertThat(edge.firstSeen()).isEqualTo(early);
        assertThat(edge.lastSeen()).isEqualTo(SEEN);
    }

    // --- Determinizm ---

    @Test
    void mergingSameInputTwiceGivesSameResult() {
        List<RawRelation> records = sampleRecords();
        assertThat(merge(records)).isEqualTo(merge(records));
    }

    @Test
    void inputOrderDoesNotChangeResult() {
        List<RawRelation> records = sampleRecords();
        MergeResult expected = merge(records);

        for (long seed = 1; seed <= 5; seed++) {
            List<RawRelation> shuffled = new ArrayList<>(records);
            Collections.shuffle(shuffled, new Random(seed));
            assertThat(merge(shuffled)).isEqualTo(expected);
        }
    }

    @Test
    void sourcesHaveFixedOrder() {
        MergedEdge edge = only(merge(List.of(
                calls("transfer", "fraud", MANUAL, SCAN),
                calls("transfer", "fraud", STATIC, SCAN),
                tracedCalls("transfer", "fraud", SEEN, new RelationMetrics(1L, 0.0, 1.0)))));
        assertThat(edge.sources()).containsExactly(TRACE, STATIC, MANUAL);
    }

    // --- Öz döngü ---

    @Test
    void selfLoopAfterAliasResolutionIsDroppedWithWarning() {
        MergeResult result = merge(List.of(
                calls("account-service", "account", STATIC, SCAN),
                calls("transfer", "account", STATIC, SCAN)));

        assertThat(result.edges()).extracting(MergedEdge::from).containsExactly(NodeRef.service("transfer"));
        assertThat(result.warnings()).hasSize(1);
        assertThat(result.warnings().get(0)).contains("account-service").contains("account");
    }

    private static List<RawRelation> sampleRecords() {
        return List.of(
                calls("transfer", "account-service", STATIC, SCAN),
                tracedCalls("transfer", "account", SEEN, new RelationMetrics(120L, 0.01, 25.0)),
                calls("transfer", "notification", STATIC, SCAN),
                calls("ledger", "core-banking", MANUAL, SCAN),
                calls("account-service", "account", STATIC, SCAN),
                new RawRelation(RelationType.PUBLISHES, NodeRef.service("transfer"),
                        NodeRef.topic("kafka:transfer.completed"), TRACE, SEEN, new RelationMetrics(8L, 0.0, 3.0)),
                new RawRelation(RelationType.CALLS_ENDPOINT, NodeRef.service("transfer"),
                        NodeRef.endpoint("account-service GET /accounts/{accountId}"), STATIC, SCAN),
                new RawRelation(RelationType.CALLS_ENDPOINT, NodeRef.service("transfer"),
                        NodeRef.endpoint("account GET /accounts/{id}"), TRACE, SEEN, new RelationMetrics(9L, 0.0, 7.0)));
    }
}
