package com.depmap.testbed.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Gerçek (gömülü) Kafka'ya yazım. Topic adı burada başka bir değere ezilir: olay o topic'e düşüyorsa
 * adın koddan değil konfigürasyondan geldiği kanıtlanır.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "topics.transfer-completed=" + TransferCompletedKafkaTest.TOPIC)
@EmbeddedKafka(partitions = 1, topics = TransferCompletedKafkaTest.TOPIC,
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
class TransferCompletedKafkaTest {

    static final String TOPIC = "test.transfer.completed";

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private FraudClient fraudClient;

    @MockitoBean
    private AccountClient accountClient;

    @MockitoBean
    private NotificationClient notificationClient;

    @Test
    @SuppressWarnings("rawtypes")
    void completedTransferLandsOnConfiguredTopic() throws Exception {
        when(fraudClient.check(any())).thenReturn(new FraudClient.FraudDecision("C1", "APPROVE", null));
        when(accountClient.balance("A1")).thenReturn(
                new AccountClient.AccountBalance("A1", "C1", new BigDecimal("1000.00"), "TRY"));

        ResponseEntity<Map> response = rest.postForEntity("/transfers", Map.of("customerId", "C1",
                "fromAccountId", "A1", "toAccountId", "A3", "amount", new BigDecimal("250")), Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);

        Map<String, Object> props = KafkaTestUtils.consumerProps("transfer-test", "false", broker);
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props,
                new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            broker.consumeFromAnEmbeddedTopic(consumer, TOPIC);
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, TOPIC,
                    Duration.ofSeconds(15));

            assertThat(record.key()).isEqualTo(response.getBody().get("transferId"));
            JsonNode json = objectMapper.readTree(record.value());
            assertThat(json.get("transferId").asText()).isEqualTo(record.key());
            assertThat(json.get("amount").decimalValue()).isEqualByComparingTo("250");
            // Tip başlığı yok: tüketici transfer'in sınıf adını bilmek zorunda kalmaz.
            assertThat(record.headers().lastHeader("__TypeId__")).isNull();
        }
    }
}
