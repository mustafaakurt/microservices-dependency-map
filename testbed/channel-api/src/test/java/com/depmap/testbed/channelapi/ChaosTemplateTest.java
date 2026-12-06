package com.depmap.testbed.channelapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.depmap.testbed.common.chaos.ChaosSettings;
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

/** Chaos ucu B2 şablonundan (service-common) gelir; demo profilinde channel-api'nin kendi uçlarını da bozar (S7). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
class ChaosTemplateTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ChaosSettings settings;

    @MockitoBean
    private CustomerClient customerClient;

    @MockitoBean
    private AccountClient accountClient;

    @MockitoBean
    private TransferClient transferClient;

    @AfterEach
    void reset() {
        settings.update(0, 0);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void fullErrorRateFailsChannelEndpointsWithoutCallingDownstream() {
        ResponseEntity<Map> chaos = rest.postForEntity("/admin/chaos",
                Map.of("latencyMs", 0, "errorRatePercent", 100), Map.class);
        assertThat(chaos.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> customer = rest.getForEntity("/api/customers/C1", Map.class);
        ResponseEntity<Map> transfer = rest.postForEntity("/api/transfers",
                Map.of("customerId", "C1", "fromAccountId", "A1", "toAccountId", "A3", "amount", 10000), Map.class);

        assertThat(customer.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(customer.getBody()).containsEntry("code", "CHAOS_INJECTED");
        assertThat(transfer.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(transfer.getBody()).containsEntry("code", "CHAOS_INJECTED");
        verifyNoInteractions(customerClient, accountClient, transferClient);
    }

    @Test
    void healthStaysUpUnderFullErrorRate() {
        settings.update(0, 100);

        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
