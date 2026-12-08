package com.depmap.merge;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.testsupport.GroundTruth;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** DEPENDS_ON türetmesi (Mimari bölüm 3). Kesin eşiği dokümandaki değer: 7. */
class DependencyDeriverTest {

    private static final int CERTAIN_THRESHOLD = 7;
    private static final Instant T = Instant.parse("2026-12-07T19:20:00Z");

    private final DependencyDeriver deriver = new DependencyDeriver(CERTAIN_THRESHOLD);

    @Test
    void callerDependsOnCallee() {
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.CALLS, NodeRef.service("channel-api"), NodeRef.service("transfer"), 8,
                        Source.TRACE, Source.STATIC)));

        assertThat(result).singleElement().satisfies(d -> {
            assertThat(d.from()).isEqualTo("channel-api");
            assertThat(d.to()).isEqualTo("transfer");
            assertThat(d.type()).isEqualTo(RelationType.CALLS);
            assertThat(d.confidence()).isEqualTo(8);
            assertThat(d.edgeClass()).isEqualTo(EdgeClass.KESIN);
            assertThat(d.sources()).containsExactly(Source.TRACE, Source.STATIC);
            assertThat(d.via()).isEmpty();
        });
    }

    @Test
    void consumerDependsOnProducerWithMinimumConfidenceAndUnionOfSources() {
        NodeRef topic = NodeRef.topic("kafka:transfer.completed");
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.PUBLISHES, NodeRef.service("transfer"), topic, 8, Source.TRACE, Source.STATIC),
                edge(RelationType.CONSUMES, NodeRef.service("ledger"), topic, 4, Source.MANUAL)));

        assertThat(result).singleElement().satisfies(d -> {
            assertThat(d.from()).isEqualTo("ledger");
            assertThat(d.to()).isEqualTo("transfer");
            assertThat(d.type()).isEqualTo(RelationType.CONSUMES);
            // Güven birleşik kaynaklardan yeniden hesaplanmaz; sınıf minimum güvenden gelir.
            assertThat(d.confidence()).isEqualTo(4);
            assertThat(d.edgeClass()).isEqualTo(EdgeClass.POTANSIYEL);
            assertThat(d.sources()).containsExactly(Source.TRACE, Source.STATIC, Source.MANUAL);
            assertThat(d.via()).containsExactly("kafka:transfer.completed");
        });
    }

    @Test
    void endpointLevelEdgesDoNotProduceDependencies() {
        NodeRef endpoint = NodeRef.endpoint("account GET /accounts/{id}");
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.EXPOSES, NodeRef.service("account"), endpoint, 8, Source.TRACE),
                edge(RelationType.CALLS_ENDPOINT, NodeRef.service("transfer"), endpoint, 8, Source.TRACE)));

        assertThat(result).isEmpty();
    }

    @Test
    void serviceConsumingItsOwnTopicDoesNotDependOnItself() {
        NodeRef topic = NodeRef.topic("kafka:retry");
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.PUBLISHES, NodeRef.service("ledger"), topic, 8, Source.TRACE),
                edge(RelationType.CONSUMES, NodeRef.service("ledger"), topic, 8, Source.TRACE)));

        assertThat(result).isEmpty();
    }

    @Test
    void topicWithoutProducerOrConsumerProducesNothing() {
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.PUBLISHES, NodeRef.service("transfer"), NodeRef.topic("kafka:a"), 8, Source.TRACE),
                edge(RelationType.CONSUMES, NodeRef.service("ledger"), NodeRef.topic("kafka:b"), 8, Source.TRACE)));

        assertThat(result).isEmpty();
    }

    @Test
    void samePairIsOneDependencyWithStrongestPathAndCallsType() {
        NodeRef a = NodeRef.topic("kafka:a");
        NodeRef b = NodeRef.topic("kafka:b");
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.CALLS, NodeRef.service("ledger"), NodeRef.service("transfer"), 3, Source.STATIC),
                edge(RelationType.PUBLISHES, NodeRef.service("transfer"), b, 8, Source.TRACE),
                edge(RelationType.CONSUMES, NodeRef.service("ledger"), b, 9, Source.TRACE),
                edge(RelationType.PUBLISHES, NodeRef.service("transfer"), a, 5, Source.MANUAL),
                edge(RelationType.CONSUMES, NodeRef.service("ledger"), a, 6, Source.MANUAL)));

        assertThat(result).singleElement().satisfies(d -> {
            assertThat(d.from()).isEqualTo("ledger");
            assertThat(d.to()).isEqualTo("transfer");
            assertThat(d.type()).isEqualTo(RelationType.CALLS);
            assertThat(d.confidence()).isEqualTo(8);
            assertThat(d.edgeClass()).isEqualTo(EdgeClass.KESIN);
            assertThat(d.sources()).containsExactly(Source.TRACE, Source.STATIC, Source.MANUAL);
            assertThat(d.via()).containsExactly("kafka:a", "kafka:b");
        });
    }

    @Test
    void consumesTypeWhenOnlyMessagingPathsExist() {
        NodeRef topic = NodeRef.topic("kafka:a");
        List<DerivedDependency> result = deriver.derive(List.of(
                edge(RelationType.PUBLISHES, NodeRef.service("transfer"), topic, 7, Source.TRACE),
                edge(RelationType.CONSUMES, NodeRef.service("ledger"), topic, 7, Source.TRACE),
                edge(RelationType.PUBLISHES, NodeRef.service("account"), topic, 7, Source.TRACE)));

        assertThat(result).extracting(DerivedDependency::from, DerivedDependency::to, DerivedDependency::type)
                .containsExactly(
                        tuple("ledger", "account", RelationType.CONSUMES),
                        tuple("ledger", "transfer", RelationType.CONSUMES));
    }

    @Test
    void groundTruthKafkaChainPointsFromConsumerToProducer() {
        List<MergedEdge> edges = GroundTruth.relations().stream()
                .filter(r -> r.type() != RelationType.CALLS_ENDPOINT && r.type() != RelationType.EXPOSES)
                .map(r -> edge(r.type(), NodeRef.service(r.from()),
                        r.type() == RelationType.CALLS ? NodeRef.service(r.to()) : NodeRef.topic(r.to()),
                        8, Source.TRACE))
                .toList();

        List<DerivedDependency> result = deriver.derive(edges);

        assertThat(result).anySatisfy(d -> {
            assertThat(d.from()).isEqualTo("ledger");
            assertThat(d.to()).isEqualTo("transfer");
            assertThat(d.type()).isEqualTo(RelationType.CONSUMES);
        });
        assertThat(result).anySatisfy(d -> {
            assertThat(d.from()).isEqualTo("notification");
            assertThat(d.to()).isEqualTo("ledger");
            assertThat(d.type()).isEqualTo(RelationType.CONSUMES);
        });
        // Üretici tüketiciye bağımlı değildir: Kafka zinciri ters yönde DEPENDS_ON üretmez.
        assertThat(result).noneSatisfy(d -> {
            assertThat(d.from()).isEqualTo("transfer");
            assertThat(d.to()).isEqualTo("ledger");
        });
    }

    private static MergedEdge edge(RelationType type, NodeRef from, NodeRef to, int confidence, Source... sources) {
        Set<Source> set = EnumSet.copyOf(List.of(sources));
        EdgeClass edgeClass = confidence >= CERTAIN_THRESHOLD ? EdgeClass.KESIN : EdgeClass.POTANSIYEL;
        Instant traceLastSeen = set.contains(Source.TRACE) ? T : null;
        return new MergedEdge(type, from, to, set, confidence, edgeClass, RelationMetrics.NONE, T, T, traceLastSeen);
    }
}
