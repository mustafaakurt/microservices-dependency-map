package com.depmap.testbed.channelapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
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

/** Uçların davranışı; customer ve account client'ları taklit edilir. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChannelControllerTest {

    @Autowired
    private TestRestTemplate rest;

    @MockitoBean
    private CustomerClient customerClient;

    @MockitoBean
    private AccountClient accountClient;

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
    void downstreamNotFoundBecomesNotFound() {
        when(customerClient.customer("X9")).thenThrow(mock(FeignException.NotFound.class));

        assertThat(rest.getForEntity("/api/customers/X9", String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}
