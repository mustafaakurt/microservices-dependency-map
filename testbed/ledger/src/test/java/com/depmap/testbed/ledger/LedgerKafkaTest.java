package com.depmap.testbed.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

/**
 * Gömülü Kafka ile uçtan uca halka: giriş topic'ine transfer olayı düşer, çıkış topic'inde muhasebe kaydı çıkar.
 * Topic adları başka değerlere ezilir; kayıt o topic'lerde akıyorsa adlar koddan değil konfigürasyondan gelir.
 */
@SpringBootTest(properties = {
        "topics.transfer-completed=" + LedgerKafkaTest.IN,
        "topics.ledger-posted=" + LedgerKafkaTest.OUT})
@EmbeddedKafka(partitions = 1, topics = {LedgerKafkaTest.IN, LedgerKafkaTest.OUT},
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class LedgerKafkaTest {

    static final String IN = "test.transfer.completed";
    static final String OUT = "test.ledger.posted";

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void transferCompletedOnInputTopicYieldsLedgerPostedOnOutputTopic() throws Exception {
        kafkaTemplate.send(IN, "T9", """
                {"transferId":"T9","customerId":"C2","fromAccountId":"A2","toAccountId":"A1",
                 "amount":750.50,"currency":"TRY","completedAt":"2026-12-07T10:00:00Z"}""").join();

        Map<String, Object> props = KafkaTestUtils.consumerProps("ledger-test", "false", broker);
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props,
                new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, OUT);
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, OUT,
                    Duration.ofSeconds(20));

            assertThat(record.key()).isEqualTo("T9");
            JsonNode json = objectMapper.readTree(record.value());
            assertThat(json.get("transferId").asText()).isEqualTo("T9");
            assertThat(json.get("customerId").asText()).isEqualTo("C2");
            assertThat(json.get("amount").decimalValue()).isEqualByComparingTo("750.50");
        }
    }
}
