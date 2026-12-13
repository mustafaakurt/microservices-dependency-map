package com.depmap.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.depmap.adapter.RelationMetrics;
import java.util.List;
import org.junit.jupiter.api.Test;

/** API sözleşmesi bölüm 3, /services/{name} metrics: toplam, ağırlıklı ortalama, en yüksek p95. */
class CallMetricsSummaryTest {

    @Test
    void callCountIsSummed() {
        CallMetricsSummary m = CallMetricsSummary.of(List.of(
                new RelationMetrics(100L, 0.01, 50.0), new RelationMetrics(300L, 0.05, 30.0)));

        assertThat(m.callCount()).isEqualTo(400L);
    }

    @Test
    void errorRateIsWeightedByCallCount() {
        // (100 * 0,01 + 300 * 0,05) / 400 = 16 / 400 = 0,04; düz ortalama 0,03 olurdu.
        CallMetricsSummary m = CallMetricsSummary.of(List.of(
                new RelationMetrics(100L, 0.01, 50.0), new RelationMetrics(300L, 0.05, 30.0)));

        assertThat(m.errorRate()).isCloseTo(0.04, within(1e-12));
    }

    @Test
    void p95IsTheHighestEdgeValueBecausePercentilesCannotBeAveraged() {
        CallMetricsSummary m = CallMetricsSummary.of(List.of(
                new RelationMetrics(100L, 0.01, 50.0), new RelationMetrics(300L, 0.05, 30.0),
                new RelationMetrics(5L, 0.0, 120.0)));

        assertThat(m.p95Ms()).isEqualTo(120.0);
    }

    @Test
    void edgesWithoutTraceMetricsAreIgnored() {
        CallMetricsSummary m = CallMetricsSummary.of(List.of(
                new RelationMetrics(100L, 0.01, 50.0), RelationMetrics.NONE));

        assertThat(m).isEqualTo(new CallMetricsSummary(100L, 0.01, 50.0));
    }

    @Test
    void withoutTraceAllFieldsAreNullNotZero() {
        assertThat(CallMetricsSummary.of(List.of())).isEqualTo(new CallMetricsSummary(null, null, null));
        assertThat(CallMetricsSummary.of(List.of(RelationMetrics.NONE, RelationMetrics.NONE)))
                .isEqualTo(new CallMetricsSummary(null, null, null));
    }

    @Test
    void errorRateIsNullWhenNoCallsWereCounted() {
        CallMetricsSummary m = CallMetricsSummary.of(List.of(new RelationMetrics(0L, 0.0, 10.0)));

        assertThat(m).isEqualTo(new CallMetricsSummary(0L, null, 10.0));
    }
}
