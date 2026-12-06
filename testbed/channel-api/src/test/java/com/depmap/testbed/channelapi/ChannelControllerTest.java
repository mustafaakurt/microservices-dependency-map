package com.depmap.testbed.channelapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import feign.FeignException;
import feign.Request;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Uçların davranışı; customer, account ve transfer client'ları taklit edilir. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChannelControllerTest {

    @Autowired
    private TestRestTemplate rest;

    @MockitoBean
    private CustomerClient customerClient;

    @MockitoBean
    private AccountClient accountClient;

    @MockitoBean
    private TransferClient transferClient;

    @Value("${spring.application.name}")
    private String serviceName;

    @Test
    void serviceNameIsChannelApi() {
        assertThat(serviceName).isEqualTo("channel-api");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void customerQueryIsForwardedToCustomerService() {
        when(customerClient.customer("C1")).thenReturn(Map.of("id", "C1", "status", "ACTIVE"));

        ResponseEntity<Map> response = rest.getForEntity("/api/customers/C1", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("id", "C1").containsEntry("status", "ACTIVE");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void balanceQueryIsForwardedToAccountService() {
        when(accountClient.balance("A1")).thenReturn(Map.of("accountId", "A1", "ownerStatus", "ACTIVE"));

        ResponseEntity<Map> response = rest.getForEntity("/api/accounts/A1/balance", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("accountId", "A1");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void transferRequestIsForwardedToTransferService() {
        Map<String, Object> request = Map.of("customerId", "C1", "fromAccountId", "A1", "toAccountId", "A3",
                "amount", 10000);
        when(transferClient.transfer(request)).thenReturn(Map.of("status", "COMPLETED", "transferId", "T1"));

        ResponseEntity<Map> response = rest.postForEntity("/api/transfers", request, Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "COMPLETED");
        verify(transferClient).transfer(request);
    }

    @Test
    void transferRejectionKeepsStatusAndBody() {
        Request feignRequest = Request.create(Request.HttpMethod.POST, "/transfers", Map.of(), null,
                StandardCharsets.UTF_8, null);
        byte[] body = "{\"status\":\"REJECTED\",\"reason\":\"CUSTOMER_BLOCKED\"}".getBytes(StandardCharsets.UTF_8);
        when(transferClient.transfer(any())).thenThrow(
                new FeignException.UnprocessableEntity("422", feignRequest, body, Map.of()));

        ResponseEntity<String> response = rest.postForEntity("/api/transfers",
                Map.of("customerId", "C3", "fromAccountId", "A4", "toAccountId", "A1", "amount", 10), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).contains("\"status\":\"REJECTED\"").contains("CUSTOMER_BLOCKED");
    }

    @Test
    void downstreamNotFoundBecomesNotFound() {
        when(customerClient.customer("X9")).thenThrow(mock(FeignException.NotFound.class));

        assertThat(rest.getForEntity("/api/customers/X9", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void chaosEndpointIsClosedOutsideDemoProfile() {
        assertThat(rest.postForEntity("/admin/chaos", Map.of("latencyMs", 0, "errorRatePercent", 100), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
