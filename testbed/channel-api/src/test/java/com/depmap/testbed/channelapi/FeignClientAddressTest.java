package com.depmap.testbed.channelapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Gerçek Feign istekleri clients.customer.url ve clients.account.url adreslerine gider
 * (kabul kriteri: adres yml'dan okunur). İki adres ayrı stub'dır; karışırlarsa test düşer.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class FeignClientAddressTest {

    // Bağlam kurulmadan önce adresler belli olmalı; @DynamicPropertySource bu alanları okur.
    private static final StubServer CUSTOMER = new StubServer(Map.of(
            "/customers/C1", "{\"id\":\"C1\",\"source\":\"customer-stub\"}"));
    private static final StubServer ACCOUNT = new StubServer(Map.of(
            "/accounts/A1/balance", "{\"accountId\":\"A1\",\"source\":\"account-stub\"}"));
    private static final StubServer TRANSFER = new StubServer(Map.of(
            "/transfers", "{\"status\":\"COMPLETED\",\"source\":\"transfer-stub\"}"));

    @DynamicPropertySource
    static void clientUrls(DynamicPropertyRegistry registry) {
        registry.add("clients.customer.url", CUSTOMER::url);
        registry.add("clients.account.url", ACCOUNT::url);
        registry.add("clients.transfer.url", TRANSFER::url);
    }

    @AfterAll
    static void stop() {
        CUSTOMER.stop();
        ACCOUNT.stop();
        TRANSFER.stop();
    }

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("rawtypes")
    void customerClientCallsConfiguredAddress() {
        ResponseEntity<Map> response = rest.getForEntity("/api/customers/C1", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("source", "customer-stub");
        assertThat(CUSTOMER.requests()).containsExactly("/customers/C1");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void accountClientCallsConfiguredAddress() {
        ResponseEntity<Map> response = rest.getForEntity("/api/accounts/A1/balance", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("source", "account-stub");
        assertThat(ACCOUNT.requests()).containsExactly("/accounts/A1/balance");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void transferClientCallsConfiguredAddress() {
        ResponseEntity<Map> response = rest.postForEntity("/api/transfers",
                Map.of("customerId", "C1", "fromAccountId", "A1", "toAccountId", "A3", "amount", 10000), Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("source", "transfer-stub");
        assertThat(TRANSFER.requests()).containsExactly("/transfers");
    }
}
