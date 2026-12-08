package com.depmap.testbed.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Gerçek Feign istekleri clients.*.url adreslerine gider (adres yml'dan okunur). Üç adres ayrı stub'dır;
 * karışırlarsa test düşer. Ayrıca S6 için Feign adının "account-service" olduğu kilitlenir.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class TransferFeignClientTest {

    // Bağlam kurulmadan önce adresler belli olmalı; @DynamicPropertySource bu alanları okur.
    private static final StubServer FRAUD = new StubServer(Map.of(
            "/fraud/check", "{\"customerId\":\"C1\",\"decision\":\"APPROVE\"}"));
    private static final StubServer ACCOUNT = new StubServer(Map.of(
            "/accounts/A1/balance",
            "{\"accountId\":\"A1\",\"customerId\":\"C1\",\"balance\":200000.00,\"currency\":\"TRY\"}"));
    private static final StubServer NOTIFICATION = new StubServer(Map.of("/notifications", "{}"));

    @DynamicPropertySource
    static void clientUrls(DynamicPropertyRegistry registry) {
        registry.add("clients.fraud.url", FRAUD::url);
        registry.add("clients.account.url", ACCOUNT::url);
        registry.add("clients.notification.url", NOTIFICATION::url);
    }

    @AfterAll
    static void stop() {
        FRAUD.stop();
        ACCOUNT.stop();
        NOTIFICATION.stop();
    }

    @Autowired
    private TestRestTemplate rest;

    // Kafka zinciri bu testin konusu değil; gerçek yayıncı yerel Kafka'yı beklemesin.
    @MockitoBean
    private TransferCompletedPublisher completedPublisher;

    @BeforeEach
    void clear() {
        FRAUD.requests().clear();
        ACCOUNT.requests().clear();
        NOTIFICATION.requests().clear();
    }

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> post(String amount) {
        return rest.postForEntity("/transfers", Map.of("customerId", "C1", "fromAccountId", "A1",
                "toAccountId", "A3", "amount", new BigDecimal(amount)), Map.class);
    }

    @Test
    void accountClientUsesAliasNameAccountService() {
        // Statik tarayıcının okuyacağı değer annotation'daki addır; gerçek servis adı "account"tır.
        assertThat(AccountClient.class.getAnnotation(FeignClient.class).name()).isEqualTo("account-service");
    }

    @Test
    void highAmountTransferCallsAllThreeConfiguredAddresses() {
        assertThat(post("100000").getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(FRAUD.requests()).containsExactly("POST /fraud/check");
        assertThat(ACCOUNT.requests()).containsExactly("GET /accounts/A1/balance");
        assertThat(NOTIFICATION.requests()).containsExactly("POST /notifications");
    }

    @Test
    void lowAmountTransferNeverReachesNotificationAddress() {
        assertThat(post("10000").getStatusCode()).isEqualTo(HttpStatus.OK);

        assertThat(FRAUD.requests()).hasSize(1);
        assertThat(ACCOUNT.requests()).hasSize(1);
        assertThat(NOTIFICATION.requests()).isEmpty();
    }
}
