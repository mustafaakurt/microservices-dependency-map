package com.depmap.testbed.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Uçların davranışı; account client'ı taklit edilir. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CustomerControllerTest {

    @Autowired
    private TestRestTemplate rest;

    @MockitoBean
    private AccountClient accountClient;

    @Value("${spring.application.name}")
    private String serviceName;

    @Test
    void serviceNameIsCustomer() {
        assertThat(serviceName).isEqualTo("customer");
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void customerIncludesAccountSummaryFromAccountService() {
        when(accountClient.summary("C1"))
                .thenReturn(new AccountClient.AccountSummary("C1", 2, new BigDecimal("17500.50"), "TRY"));

        ResponseEntity<Map> response = rest.getForEntity("/customers/C1", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "C1").containsEntry("status", "ACTIVE");
        assertThat((Map<String, Object>) response.getBody().get("accounts")).containsEntry("accountCount", 2);
        verify(accountClient).summary("C1");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void statusEndpointDoesNotCallAccountSoTheCycleEnds() {
        ResponseEntity<Map> response = rest.getForEntity("/customers/C3/status", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "C3").containsEntry("status", "BLOCKED");
        verifyNoInteractions(accountClient);
    }

    @Test
    void unknownCustomerIsNotFoundWithoutCallingAccount() {
        assertThat(rest.getForEntity("/customers/X9", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(rest.getForEntity("/customers/X9/status", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(accountClient);
    }

    @Test
    void chaosEndpointIsClosedOutsideDemoProfile() {
        assertThat(rest.postForEntity("/admin/chaos", Map.of("latencyMs", 0, "errorRatePercent", 100), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
