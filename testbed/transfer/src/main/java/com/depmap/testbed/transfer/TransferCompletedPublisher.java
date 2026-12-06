package com.depmap.testbed.transfer;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Ground truth #10 (S4, asenkron zincir): tamamlanan transferi Kafka'ya yazar. Topic adı application.yml'dedir.
 * Mesaj düz JSON metnidir; Spring'in tip başlığı kullanılmaz, böylece tüketici transfer'in sınıflarını bilmez.
 */
@Component
public class TransferCompletedPublisher {

    private static final Logger log = LoggerFactory.getLogger(TransferCompletedPublisher.class);

    public record TransferCompleted(String transferId, String customerId, String fromAccountId, String toAccountId,
            BigDecimal amount, String currency, Instant completedAt) {
    }

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String topic;

    public TransferCompletedPublisher(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
            @Value("${topics.transfer-completed}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    // Olay, transferin sonucu değil yan etkisidir: Kafka erişilemezse transfer yine tamamlanır ama hata görünür kalır.
    public void publish(TransferCompleted event) {
        String payload = toJson(event);
        try {
            kafkaTemplate.send(topic, event.transferId(), payload).whenComplete((result, error) -> {
                if (error != null) {
                    warn(event, error);
                }
            });
        } catch (KafkaException e) {
            warn(event, e);
        }
    }

    private void warn(TransferCompleted event, Throwable error) {
        log.warn("Olay yayınlanamadı, transfer yine tamamlandı: topic={} transferId={} hata={}",
                topic, event.transferId(), error.getMessage());
    }

    private String toJson(TransferCompleted event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("transfer.completed olayı JSON'a çevrilemedi", e);
        }
    }
}
