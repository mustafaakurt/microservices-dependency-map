package com.depmap.testbed.common.chaos;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.listener.RecordInterceptor;

/**
 * Kafka tüketicisine chaos uygular. Fırlatılan hata listener hatası gibi ele alınır: container'ın
 * error handler'ı devreye girer ve OTel'in tüketici span'i hata olarak kapanır.
 */
public class ChaosRecordInterceptor implements RecordInterceptor<Object, Object> {

    private final ChaosEngine engine;

    public ChaosRecordInterceptor(ChaosEngine engine) {
        this.engine = engine;
    }

    @Override
    public ConsumerRecord<Object, Object> intercept(ConsumerRecord<Object, Object> record,
                                                    Consumer<Object, Object> consumer) {
        engine.apply();
        return record;
    }
}
