package com.depmap.testbed.transfer;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Feign read timeout'u yml'deki ${FEIGN_READ_TIMEOUT_MS} yer tutucusundan gelir. Yavaş notification
 * transferi bu süreden fazla bekletmez; zaman aşımı WARN olarak loglanır, transfer tamamlanır.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class NotificationTimeoutTest {

    private static final long NOTIFICATION_DELAY_MS = 3000;
    private static final long READ_TIMEOUT_MS = 300;

    private static final StubServer FRAUD = new StubServer(Map.of(
            "/fraud/check", "{\"customerId\":\"C1\",\"decision\":\"APPROVE\"}"));
    private static final StubServer ACCOUNT = new StubServer(Map.of(
            "/accounts/A1/balance",
            "{\"accountId\":\"A1\",\"customerId\":\"C1\",\"balance\":200000.00,\"currency\":\"TRY\"}"));
    private static final StubServer SLOW_NOTIFICATION = new StubServer(Map.of("/notifications", "{}"),
            NOTIFICATION_DELAY_MS);

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("clients.fraud.url", FRAUD::url);
        registry.add("clients.account.url", ACCOUNT::url);
        registry.add("clients.notification.url", SLOW_NOTIFICATION::url);
        // Ortam değişkeni adıyla verilir: yml'deki yer tutucunun gerçekten okunduğunu sınar.
        registry.add("FEIGN_READ_TIMEOUT_MS", () -> String.valueOf(READ_TIMEOUT_MS));
    }

    @AfterAll
    static void stop() {
        FRAUD.stop();
        ACCOUNT.stop();
        SLOW_NOTIFICATION.stop();
    }

    @Autowired
    private TestRestTemplate rest;

    // Kafka zinciri bu testin konusu değil; gerçek yayıncı yerel Kafka'yı beklemesin.
    @MockitoBean
    private TransferCompletedPublisher completedPublisher;

    @Test
    @SuppressWarnings("rawtypes")
    void slowNotificationTimesOutAndTransferStillCompletes(CapturedOutput output) {
        long start = System.nanoTime();
        ResponseEntity<Map> response = rest.postForEntity("/transfers", Map.of("customerId", "C1",
                "fromAccountId", "A1", "toAccountId", "A3", "amount", new BigDecimal("100000")), Map.class);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "COMPLETED");
        assertThat(SLOW_NOTIFICATION.requests()).containsExactly("POST /notifications");
        assertThat(elapsedMs).isLessThan(NOTIFICATION_DELAY_MS);
        assertThat(output.getOut()).contains("WARN").contains("hedefServis=notification");
    }
}
