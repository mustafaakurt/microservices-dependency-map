package com.depmap.testbed.account;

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

/** Gerçek Feign isteği clients.customer.url adresine gider (kabul kriteri: adres yml'dan okunur). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CustomerClientAddressTest {

    // Bağlam kurulmadan önce adres belli olmalı; @DynamicPropertySource bu alanı okur.
    private static final StubServer CUSTOMER = new StubServer(Map.of(
            "/customers/C2/status", "{\"id\":\"C2\",\"status\":\"STUB\"}"));

    @DynamicPropertySource
    static void customerUrl(DynamicPropertyRegistry registry) {
        registry.add("clients.customer.url", CUSTOMER::url);
    }

    @AfterAll
    static void stop() {
        CUSTOMER.stop();
    }

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings("rawtypes")
    void feignCallsConfiguredCustomerAddress() {
        ResponseEntity<Map> response = rest.getForEntity("/accounts/A3/balance", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("ownerStatus", "STUB");
        assertThat(CUSTOMER.requests()).containsExactly("/customers/C2/status");
    }
}
