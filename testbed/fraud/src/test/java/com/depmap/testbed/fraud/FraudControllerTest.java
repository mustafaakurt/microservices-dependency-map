package com.depmap.testbed.fraud;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import feign.FeignException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Ucun davranışı; customer client'ı taklit edilir. Profil: varsayılan (demo değil). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FraudControllerTest {

    @Autowired
    private TestRestTemplate rest;

    @MockitoBean
    private CustomerClient customerClient;

    @Value("${spring.application.name}")
    private String serviceName;

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> check(String customerId) {
        return rest.postForEntity("/fraud/check", Map.of("customerId", customerId, "amount", 100000), Map.class);
    }

    @Test
    void serviceNameIsFraud() {
        assertThat(serviceName).isEqualTo("fraud");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void activeCustomerIsApproved() {
        when(customerClient.status("C1")).thenReturn(new CustomerClient.CustomerStatus("C1", "ACTIVE"));

        ResponseEntity<Map> response = check("C1");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("customerId", "C1").containsEntry("decision", "APPROVE");
        verify(customerClient).status("C1");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void blockedCustomerIsRejected() {
        when(customerClient.status("C3")).thenReturn(new CustomerClient.CustomerStatus("C3", "BLOCKED"));

        ResponseEntity<Map> response = check("C3");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("decision", "REJECT").containsEntry("reason", "CUSTOMER_BLOCKED");
    }

    @Test
    void unknownCustomerIsNotFound() {
        when(customerClient.status("X9")).thenThrow(mock(FeignException.NotFound.class));

        assertThat(check("X9").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void missingCustomerIdIsBadRequest() {
        assertThat(rest.postForEntity("/fraud/check", Map.of("amount", 1000), String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(customerClient);
    }

    @Test
    void chaosEndpointIsClosedOutsideDemoProfile() {
        assertThat(rest.postForEntity("/admin/chaos", Map.of("latencyMs", 0, "errorRatePercent", 100), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
