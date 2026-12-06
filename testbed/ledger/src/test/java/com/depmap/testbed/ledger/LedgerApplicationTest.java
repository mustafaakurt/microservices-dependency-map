package com.depmap.testbed.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

/** Servis adı, sağlık ucu ve topic adlarının yml'den gelmesi. Kafka bağlantısı bu testin konusu değil. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "spring.kafka.listener.auto-startup=false")
class LedgerApplicationTest {

    @Autowired
    private TestRestTemplate rest;

    @Value("${spring.application.name}")
    private String serviceName;

    @Value("${topics.transfer-completed}")
    private String transferCompletedTopic;

    @Value("${topics.ledger-posted}")
    private String ledgerPostedTopic;

    @Test
    void serviceNameIsLedger() {
        assertThat(serviceName).isEqualTo("ledger");
    }

    @Test
    void topicNamesComeFromApplicationYml() {
        assertThat(transferCompletedTopic).isEqualTo("transfer.completed");
        assertThat(ledgerPostedTopic).isEqualTo("ledger.posted");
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
