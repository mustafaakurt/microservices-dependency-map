package com.depmap.testbed.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.depmap.testbed.common.chaos.ChaosSettings;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Chaos ucu B2 şablonundan (service-common) gelir; demo profilinde transfer'in kendi ucunu da bozar. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
class ChaosTemplateTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ChaosSettings settings;

    @MockitoBean
    private FraudClient fraudClient;

    @MockitoBean
    private AccountClient accountClient;

    @MockitoBean
    private NotificationClient notificationClient;

    @MockitoBean
    private TransferCompletedPublisher completedPublisher;

    @AfterEach
    void reset() {
        settings.update(0, 0);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void fullErrorRateFailsTransferEndpointWithoutCallingDownstream() {
        ResponseEntity<Map> chaos = rest.postForEntity("/admin/chaos",
                Map.of("latencyMs", 0, "errorRatePercent", 100), Map.class);
        assertThat(chaos.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> response = rest.postForEntity("/transfers", Map.of("customerId", "C1",
                "fromAccountId", "A1", "toAccountId", "A3", "amount", new BigDecimal("10000")), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).containsEntry("code", "CHAOS_INJECTED");
        verifyNoInteractions(fraudClient, accountClient, notificationClient);
    }

    @Test
    void healthStaysUpUnderFullErrorRate() {
        settings.update(0, 100);

        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
