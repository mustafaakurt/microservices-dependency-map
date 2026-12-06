package com.depmap.testbed.ledger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

/** Gelen transfer olayından muhasebe kaydı üretimi; Kafka taklit edilir. */
class TransferCompletedListenerTest {

    // transfer'in yazdığı biçim; completedAt gibi ledger'ın kullanmadığı alanlar da gelir.
    private static final String TRANSFER_COMPLETED = """
            {"transferId":"T1","customerId":"C1","fromAccountId":"A1","toAccountId":"A3",
             "amount":10000,"currency":"TRY","completedAt":"2026-12-07T10:00:00Z"}""";

    // Spring Boot'un ObjectMapper'ı gibi: bilinmeyen alan hata değildir.
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    @SuppressWarnings("unchecked")
    private final KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);
    private final TransferCompletedListener listener =
            new TransferCompletedListener(kafkaTemplate, objectMapper, "ledger.posted");

    @Test
    void transferCompletedProducesLedgerPostedKeyedByTransferId() throws Exception {
        when(kafkaTemplate.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));

        listener.onTransferCompleted(TRANSFER_COMPLETED);

        ArgumentCaptor<String> payload = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(eq("ledger.posted"), eq("T1"), payload.capture());
        JsonNode json = objectMapper.readTree(payload.getValue());
        assertThat(json.get("entryId").asText()).isNotBlank();
        assertThat(json.get("transferId").asText()).isEqualTo("T1");
        assertThat(json.get("customerId").asText()).isEqualTo("C1");
        assertThat(json.get("fromAccountId").asText()).isEqualTo("A1");
        assertThat(json.get("toAccountId").asText()).isEqualTo("A3");
        assertThat(json.get("amount").decimalValue()).isEqualByComparingTo("10000");
        assertThat(json.get("currency").asText()).isEqualTo("TRY");
        assertThat(json.hasNonNull("postedAt")).isTrue();
    }

    @Test
    void publishFailureSurfacesAsListenerError() {
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new KafkaException("broker yok"));
        when(kafkaTemplate.send(anyString(), anyString(), anyString())).thenReturn(failed);

        // Hata yutulmaz: container'ın error handler'ı yeniden dener, kayıt sessizce kaybolmaz.
        assertThatThrownBy(() -> listener.onTransferCompleted(TRANSFER_COMPLETED))
                .isInstanceOf(CompletionException.class);
    }
}
