package com.depmap.testbed.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Uçların davranışı; customer client'ı taklit edilir. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountControllerTest {

    @Autowired
    private TestRestTemplate rest;

    @MockitoBean
    private CustomerClient customerClient;

    @Value("${spring.application.name}")
    private String serviceName;

    @Test
    void serviceNameIsAccount() {
        assertThat(serviceName).isEqualTo("account");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void balanceIncludesOwnerStatusFromCustomerService() {
        when(customerClient.status("C1")).thenReturn(new CustomerClient.CustomerStatus("C1", "ACTIVE"));

        ResponseEntity<Map> response = rest.getForEntity("/accounts/A1/balance", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .containsEntry("accountId", "A1")
                .containsEntry("customerId", "C1")
                .containsEntry("currency", "TRY")
                .containsEntry("ownerStatus", "ACTIVE");
        verify(customerClient).status("C1");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void summaryDoesNotCallCustomerSoTheCycleEnds() {
        ResponseEntity<Map> response = rest.getForEntity("/accounts/summary?customerId=C1", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("customerId", "C1").containsEntry("accountCount", 2);
        assertThat(response.getBody().get("totalBalance").toString()).isEqualTo("17500.5");
        verifyNoInteractions(customerClient);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void summaryOfCustomerWithoutAccountsIsEmpty() {
        ResponseEntity<Map> response = rest.getForEntity("/accounts/summary?customerId=X9", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("accountCount", 0);
    }

    @Test
    void unknownAccountIsNotFoundWithoutCallingCustomer() {
        assertThat(rest.getForEntity("/accounts/X9/balance", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(customerClient);
    }

    @Test
    void chaosEndpointIsClosedOutsideDemoProfile() {
        assertThat(rest.postForEntity("/admin/chaos", Map.of("latencyMs", 0, "errorRatePercent", 100), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
