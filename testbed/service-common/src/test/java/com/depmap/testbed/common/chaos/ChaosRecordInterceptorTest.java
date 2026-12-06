package com.depmap.testbed.common.chaos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

class ChaosRecordInterceptorTest {

    private final ChaosSettings settings = new ChaosSettings();
    private final ChaosRecordInterceptor interceptor = new ChaosRecordInterceptor(new ChaosEngine(settings));
    private final ConsumerRecord<Object, Object> record =
            new ConsumerRecord<>("transfer.completed", 0, 0L, "key", "value");

    @Test
    void passesRecordThroughWhenChaosIsOff() {
        assertThat(interceptor.intercept(record, null)).isSameAs(record);
    }

    @Test
    void fullErrorRateFailsConsumption() {
        settings.update(0, 100);

        assertThatThrownBy(() -> interceptor.intercept(record, null))
                .isInstanceOf(ChaosInjectedException.class);
    }

    @Test
    void latencyDelaysConsumption() {
        settings.update(500, 0);

        long start = System.nanoTime();
        interceptor.intercept(record, null);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isGreaterThanOrEqualTo(500);
    }
}
