package com.depmap.testbed.account;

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

/**
 * Chaos ucu B2 şablonundan (service-common) gelir; demo profilinde account'un kendi ucunu da bozar.
 * S7 demosu %100 hatayı bu servise enjekte eder.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("demo")
class ChaosTemplateTest {

    @Autowired
    private TestRestTemplate rest;

    @Autowired
    private ChaosSettings settings;

    @MockitoBean
    private CustomerClient customerClient;

    @AfterEach
    void reset() {
        settings.update(0, 0);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void fullErrorRateFailsBalanceEndpointWithoutCallingCustomer() {
        ResponseEntity<Map> chaos = rest.postForEntity("/admin/chaos",
                Map.of("latencyMs", 0, "errorRatePercent", 100), Map.class);
        assertThat(chaos.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Map> response = rest.getForEntity("/accounts/A1/balance", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody()).containsEntry("code", "CHAOS_INJECTED");
        verifyNoInteractions(customerClient);
    }

    @Test
    void healthStaysUpUnderFullErrorRate() {
        settings.update(0, 100);

        assertThat(rest.getForEntity("/actuator/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }
}
