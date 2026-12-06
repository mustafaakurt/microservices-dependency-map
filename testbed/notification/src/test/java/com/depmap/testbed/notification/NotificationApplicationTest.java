package com.depmap.testbed.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

/** Servis adı, sağlık ucu, yml'deki topic adı ve #9'un hedefi olan HTTP ucu. Kafka bu testin konusu değil. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.kafka.listener.auto-startup=false")
class NotificationApplicationTest {

    @Autowired
    private TestRestTemplate rest;

    @Value("${spring.application.name}")
    private String serviceName;

    @Value("${topics.ledger-posted}")
    private String ledgerPostedTopic;

    @Test
    void serviceNameIsNotification() {
        assertThat(serviceName).isEqualTo("notification");
    }

    @Test
    void topicNameComesFromApplicationYml() {
        assertThat(ledgerPostedTopic).isEqualTo("ledger.posted");
    }

    @Test
    void highAmountAlertFromTransferIsAccepted() {
        // transfer'in NotificationClient.HighAmountAlert gövdesiyle aynı alanlar.
        Map<String, Object> alert = Map.of("type", "HIGH_AMOUNT_TRANSFER", "transferId", "T1",
                "customerId", "C1", "amount", new BigDecimal("100000"));

        assertThat(rest.postForEntity("/notifications", alert, Void.class).getStatusCode())
                .isEqualTo(HttpStatus.ACCEPTED);
    }

    @Test
    void alertWithoutCustomerIsBadRequest() {
        Map<String, Object> alert = Map.of("type", "HIGH_AMOUNT_TRANSFER", "transferId", "T1",
                "amount", new BigDecimal("100000"));

        assertThat(rest.postForEntity("/notifications", alert, String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void healthIsUp() {
        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void chaosEndpointIsClosedOutsideDemoProfile() {
        assertThat(rest.postForEntity("/admin/chaos", Map.of("latencyMs", 0, "errorRatePercent", 100), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
