package com.depmap.testbed.customer;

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

/** Gerçek Feign isteği clients.account.url adresine gider (kabul kriteri: adres yml'dan okunur). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AccountClientAddressTest {

    // Bağlam kurulmadan önce adres belli olmalı; @DynamicPropertySource bu alanı okur.
    private static final StubServer ACCOUNT = new StubServer(Map.of(
            "/accounts/summary",
            "{\"customerId\":\"C1\",\"accountCount\":7,\"totalBalance\":1.00,\"currency\":\"TRY\"}"));

    @DynamicPropertySource
    static void accountUrl(DynamicPropertyRegistry registry) {
        registry.add("clients.account.url", ACCOUNT::url);
    }

    @AfterAll
    static void stop() {
        ACCOUNT.stop();
    }

    @Autowired
    private TestRestTemplate rest;

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void feignCallsConfiguredAccountAddress() {
        ResponseEntity<Map> response = rest.getForEntity("/customers/C1", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat((Map<String, Object>) response.getBody().get("accounts")).containsEntry("accountCount", 7);
        assertThat(ACCOUNT.requests()).containsExactly("/accounts/summary?customerId=C1");
    }
}
