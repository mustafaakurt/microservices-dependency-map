package com.depmap.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class RawRelationTest {

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");

    @Test
    void carriesAllContractFields() {
        RelationMetrics metrics = new RelationMetrics(120L, 0.02, 85.5);
        RawRelation r = new RawRelation(RelationType.CALLS,
                NodeRef.service("transfer"), NodeRef.service("account"), Source.TRACE, NOW, metrics);

        assertThat(r.type()).isEqualTo(RelationType.CALLS);
        assertThat(r.from()).isEqualTo(new NodeRef("transfer", NodeKind.SERVICE));
        assertThat(r.to()).isEqualTo(new NodeRef("account", NodeKind.SERVICE));
        assertThat(r.source()).isEqualTo(Source.TRACE);
        assertThat(r.observedAt()).isEqualTo(NOW);
        assertThat(r.metrics()).isEqualTo(metrics);
    }

    @Test
    void metricsAreOptional() {
        RawRelation withoutArg = new RawRelation(RelationType.PUBLISHES,
                NodeRef.service("transfer"), NodeRef.topic("transfer.completed"), Source.STATIC, NOW);
        RawRelation withNull = new RawRelation(RelationType.PUBLISHES,
                NodeRef.service("transfer"), NodeRef.topic("transfer.completed"), Source.STATIC, NOW, null);

        assertThat(withoutArg.metrics()).isEqualTo(RelationMetrics.NONE);
        assertThat(withNull.metrics()).isEqualTo(RelationMetrics.NONE);
        assertThat(RelationMetrics.NONE.callCount()).isNull();
        assertThat(RelationMetrics.NONE.errorRate()).isNull();
        assertThat(RelationMetrics.NONE.p95Millis()).isNull();
    }

    @Test
    void requiredFieldsAreRejectedWhenNull() {
        NodeRef a = NodeRef.service("a");
        NodeRef b = NodeRef.service("b");

        assertThatThrownBy(() -> new RawRelation(null, a, b, Source.MANUAL, NOW))
                .isInstanceOf(NullPointerException.class).hasMessage("type");
        assertThatThrownBy(() -> new RawRelation(RelationType.CALLS, null, b, Source.MANUAL, NOW))
                .isInstanceOf(NullPointerException.class).hasMessage("from");
        assertThatThrownBy(() -> new RawRelation(RelationType.CALLS, a, null, Source.MANUAL, NOW))
                .isInstanceOf(NullPointerException.class).hasMessage("to");
        assertThatThrownBy(() -> new RawRelation(RelationType.CALLS, a, b, null, NOW))
                .isInstanceOf(NullPointerException.class).hasMessage("source");
        assertThatThrownBy(() -> new RawRelation(RelationType.CALLS, a, b, Source.MANUAL, null))
                .isInstanceOf(NullPointerException.class).hasMessage("observedAt");
    }

    @Test
    void nodeNameMustNotBeBlank() {
        assertThatThrownBy(() -> NodeRef.service("  ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new NodeRef(null, NodeKind.SERVICE)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new NodeRef("x", null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void metricsRejectImpossibleValues() {
        assertThatThrownBy(() -> new RelationMetrics(-1L, null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RelationMetrics(null, 1.5, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RelationMetrics(null, null, -0.1)).isInstanceOf(IllegalArgumentException.class);
    }
}
