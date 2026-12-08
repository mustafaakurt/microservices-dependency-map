package com.depmap.testbed.transfer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

/** Yayıncının mesaj biçimi ve Kafka hatasında transferi bozmaması; Kafka taklit edilir. */
@ExtendWith(OutputCaptureExtension.class)
class TransferCompletedPublisherTest {

    private static final String TOPIC = "transfer.completed";
    private static final TransferCompletedPublisher.TransferCompleted EVENT =
            new TransferCompletedPublisher.TransferCompleted("T1", "C1", "A1", "A3", new BigDecimal("10000"), "TRY",
                    Instant.parse("2026-12-07T10:00:00Z"));

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
    private TransferCompletedPublisher publisher;

    @BeforeEach
    void setUp() {
        publisher = new TransferCompletedPublisher(kafkaTemplate, objectMapper, TOPIC);
    }

    @Test
    void sendsJsonKeyedByTransferIdToConfiguredTopic() throws Exception {
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));

        publisher.publish(EVENT);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq(TOPIC), eq("T1"), payload.capture());
        JsonNode json = objectMapper.readTree(payload.getValue());
        assertThat(json.get("transferId").asText()).isEqualTo("T1");
        assertThat(json.get("customerId").asText()).isEqualTo("C1");
        assertThat(json.get("fromAccountId").asText()).isEqualTo("A1");
        assertThat(json.get("toAccountId").asText()).isEqualTo("A3");
        assertThat(json.get("amount").decimalValue()).isEqualByComparingTo("10000");
        assertThat(json.get("currency").asText()).isEqualTo("TRY");
    }

    @Test
    void asyncSendFailureIsLoggedAsWarning(CapturedOutput output) {
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new KafkaException("broker yok"));
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(failed);

        assertThatCode(() -> publisher.publish(EVENT)).doesNotThrowAnyException();
        assertThat(output.getOut()).contains("WARN").contains("topic=transfer.completed").contains("transferId=T1");
    }

    @Test
    void synchronousSendFailureDoesNotPropagate(CapturedOutput output) {
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenThrow(new KafkaException("metadata yok"));

        assertThatCode(() -> publisher.publish(EVENT)).doesNotThrowAnyException();
        assertThat(output.getOut()).contains("WARN").contains("transferId=T1");
    }
}
