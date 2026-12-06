package com.depmap.testbed.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import feign.FeignException;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/** Akışın davranışı; fraud, account ve notification client'ları taklit edilir. Profil: varsayılan (demo değil). */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class TransferControllerTest {

    @Autowired
    private TestRestTemplate rest;

    @MockitoBean
    private FraudClient fraudClient;

    @MockitoBean
    private AccountClient accountClient;

    @MockitoBean
    private NotificationClient notificationClient;

    @MockitoBean
    private TransferCompletedPublisher completedPublisher;

    @Value("${spring.application.name}")
    private String serviceName;

    @Value("${topics.transfer-completed}")
    private String transferCompletedTopic;

    @BeforeEach
    void approveAndFund() {
        when(fraudClient.check(any())).thenReturn(new FraudClient.FraudDecision("C1", "APPROVE", null));
        when(accountClient.balance("A1")).thenReturn(
                new AccountClient.AccountBalance("A1", "C1", new BigDecimal("1000000.00"), "TRY"));
    }

    private static Map<String, Object> transfer(String amount) {
        return Map.of("customerId", "C1", "fromAccountId", "A1", "toAccountId", "A3", "amount", new BigDecimal(amount));
    }

    @SuppressWarnings("rawtypes")
    private ResponseEntity<Map> post(String amount) {
        return rest.postForEntity("/transfers", transfer(amount), Map.class);
    }

    @Test
    void serviceNameIsTransfer() {
        assertThat(serviceName).isEqualTo("transfer");
    }

    @Test
    void transferCompletedTopicNameComesFromApplicationYml() {
        assertThat(transferCompletedTopic).isEqualTo("transfer.completed");
    }

    @Test
    @SuppressWarnings("rawtypes")
    void completedTransferPublishesTransferCompletedEvent() {
        ResponseEntity<Map> response = post("10000");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        ArgumentCaptor<TransferCompletedPublisher.TransferCompleted> event =
                ArgumentCaptor.forClass(TransferCompletedPublisher.TransferCompleted.class);
        verify(completedPublisher).publish(event.capture());
        assertThat(event.getValue().transferId()).isEqualTo(response.getBody().get("transferId"));
        assertThat(event.getValue().customerId()).isEqualTo("C1");
        assertThat(event.getValue().fromAccountId()).isEqualTo("A1");
        assertThat(event.getValue().toAccountId()).isEqualTo("A3");
        assertThat(event.getValue().amount()).isEqualByComparingTo("10000");
        assertThat(event.getValue().currency()).isEqualTo("TRY");
        assertThat(event.getValue().completedAt()).isNotNull();
    }

    @Test
    @SuppressWarnings("rawtypes")
    void lowAmountTransferDoesNotCallNotification() {
        ResponseEntity<Map> response = post("10000");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "COMPLETED").containsEntry("highAmount", false);
        verify(fraudClient).check(new FraudClient.FraudCheck("C1", new BigDecimal("10000")));
        verify(accountClient).balance("A1");
        verifyNoInteractions(notificationClient);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void highAmountTransferCallsNotification() {
        ResponseEntity<Map> response = post("100000");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("highAmount", true);
        ArgumentCaptor<NotificationClient.HighAmountAlert> alert =
                ArgumentCaptor.forClass(NotificationClient.HighAmountAlert.class);
        verify(notificationClient).notify(alert.capture());
        assertThat(alert.getValue().type()).isEqualTo("HIGH_AMOUNT_TRANSFER");
        assertThat(alert.getValue().customerId()).isEqualTo("C1");
        assertThat(alert.getValue().amount()).isEqualByComparingTo("100000");
        assertThat(alert.getValue().transferId()).isEqualTo(response.getBody().get("transferId"));
    }

    @Test
    void amountEqualToThresholdDoesNotCallNotification() {
        assertThat(post("50000").getStatusCode()).isEqualTo(HttpStatus.OK);
        verifyNoInteractions(notificationClient);
    }

    @Test
    void amountJustAboveThresholdCallsNotification() {
        assertThat(post("50000.01").getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(notificationClient).notify(any());
    }

    @Test
    @SuppressWarnings("rawtypes")
    void fraudRejectionStopsTheFlowBeforeAccount() {
        when(fraudClient.check(any())).thenReturn(new FraudClient.FraudDecision("C1", "REJECT", "CUSTOMER_BLOCKED"));

        ResponseEntity<Map> response = post("100000");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).containsEntry("status", "REJECTED").containsEntry("reason", "CUSTOMER_BLOCKED");
        verifyNoInteractions(accountClient, notificationClient, completedPublisher);
    }

    @Test
    @SuppressWarnings("rawtypes")
    void highAmountReachesNotificationEvenAboveDemoBalance() {
        // Demo bakiyeleri 50.000 TL altında; S3 senaryosu (100.000 TL) bakiye yüzünden kesilmemeli.
        when(accountClient.balance("A1")).thenReturn(
                new AccountClient.AccountBalance("A1", "C1", new BigDecimal("15000.00"), "TRY"));

        ResponseEntity<Map> response = post("100000");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "COMPLETED");
        verify(accountClient).balance("A1");
        verify(notificationClient).notify(any());
    }

    @Test
    @SuppressWarnings("rawtypes")
    void notificationFailureIsLoggedAndTransferStillCompletes(CapturedOutput output) {
        doThrow(mock(FeignException.ServiceUnavailable.class)).when(notificationClient).notify(any());

        ResponseEntity<Map> response = post("100000");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "COMPLETED");
        assertThat(output.getOut()).contains("WARN").contains("hedefServis=notification");
    }

    @Test
    void unknownAccountIsNotFound() {
        when(accountClient.balance("A1")).thenThrow(mock(FeignException.NotFound.class));

        assertThat(post("10000").getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        verify(notificationClient, never()).notify(any());
        verifyNoInteractions(completedPublisher);
    }

    @Test
    void invalidAmountIsBadRequest() {
        assertThat(post("-5").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verifyNoInteractions(fraudClient, accountClient, notificationClient, completedPublisher);
    }

    @Test
    void chaosEndpointIsClosedOutsideDemoProfile() {
        assertThat(rest.postForEntity("/admin/chaos", Map.of("latencyMs", 0, "errorRatePercent", 100), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }
}
