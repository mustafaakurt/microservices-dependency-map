package com.depmap.testbed.notification;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.context.EmbeddedKafka;

/**
 * Gömülü Kafka ile zincirin son halkası. Topic adı başka bir değere ezilir; bildirim o topic'ten geliyorsa
 * ad koddan değil konfigürasyondan gelir.
 */
@SpringBootTest(properties = "topics.ledger-posted=" + NotificationKafkaTest.TOPIC)
@EmbeddedKafka(partitions = 1, topics = NotificationKafkaTest.TOPIC,
        bootstrapServersProperty = "spring.kafka.bootstrap-servers")
@ExtendWith(OutputCaptureExtension.class)
class NotificationKafkaTest {

    static final String TOPIC = "test.ledger.posted";
    private static final long TIMEOUT_MS = 20_000;

    @Autowired
    private KafkaTemplate<String, String> kafkaTemplate;

    @Test
    void ledgerPostedOnConfiguredTopicTriggersNotification(CapturedOutput output) throws Exception {
        kafkaTemplate.send(TOPIC, "T7", """
                {"entryId":"E7","transferId":"T7","customerId":"C3","fromAccountId":"A1","toAccountId":"A2",
                 "amount":42,"currency":"TRY","postedAt":"2026-12-07T10:00:01Z"}""").join();

        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (!output.getOut().contains("transferId=T7") && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertThat(output.getOut()).contains("Bildirim gönderildi").contains("customerId=C3")
                .contains("transferId=T7");
    }
}
