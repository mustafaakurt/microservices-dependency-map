package com.depmap.testbed.ledger;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Ground truth #11 ve #12 (S4): transfer.completed okur, muhasebe kaydını ledger.posted'a yazar.
 * Yazım listener thread'inde yapılır; OTel agent tüketici span'ini o thread'e bağladığı için üretici span'i
 * aynı trace'e düşer ve zincir notification'a kadar tek trace olarak görünür.
 */
@Component
public class TransferCompletedListener {

    private static final Logger log = LoggerFactory.getLogger(TransferCompletedListener.class);

    /** transfer'in yayınladığı olayın ledger'ın ihtiyaç duyduğu kısmı; fazla alanlar yok sayılır. */
    record TransferCompleted(String transferId, String customerId, String fromAccountId, String toAccountId,
            BigDecimal amount, String currency) {
    }

    record LedgerPosted(String entryId, String transferId, String customerId, String fromAccountId,
            String toAccountId, BigDecimal amount, String currency, Instant postedAt) {
    }

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String ledgerPostedTopic;

    public TransferCompletedListener(KafkaTemplate<String, String> kafkaTemplate, ObjectMapper objectMapper,
            @Value("${topics.ledger-posted}") String ledgerPostedTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.ledgerPostedTopic = ledgerPostedTopic;
    }

    @KafkaListener(topics = "${topics.transfer-completed}")
    public void onTransferCompleted(String payload) throws JsonProcessingException {
        TransferCompleted transfer = objectMapper.readValue(payload, TransferCompleted.class);
        LedgerPosted entry = new LedgerPosted(UUID.randomUUID().toString(), transfer.transferId(),
                transfer.customerId(), transfer.fromAccountId(), transfer.toAccountId(), transfer.amount(),
                transfer.currency(), Instant.now());
        // Bekleyerek yazılır: yayın başarısızsa listener hatası olur, kayıt sessizce kaybolmaz ve yeniden denenir.
        kafkaTemplate.send(ledgerPostedTopic, transfer.transferId(), objectMapper.writeValueAsString(entry)).join();
        log.info("Muhasebe kaydı yazıldı: entryId={} transferId={} tutar={} {}", entry.entryId(),
                entry.transferId(), entry.amount(), entry.currency());
    }
}
