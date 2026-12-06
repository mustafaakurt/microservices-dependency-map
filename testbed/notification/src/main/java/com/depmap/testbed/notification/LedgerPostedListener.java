package com.depmap.testbed.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Ground truth #13 (S4): ledger.posted okur ve müşteriye bildirim "gönderir". Gerçek kanal (SMS, e-posta)
 * yoktur; amaç zincirin son halkasının trace'te görünmesi, bu yüzden bildirim loglanır.
 */
@Component
public class LedgerPostedListener {

    private static final Logger log = LoggerFactory.getLogger(LedgerPostedListener.class);

    /** ledger'ın yayınladığı kaydın bildirim için gereken kısmı; fazla alanlar yok sayılır. */
    record LedgerPosted(String entryId, String transferId, String customerId, BigDecimal amount, String currency) {
    }

    private final ObjectMapper objectMapper;

    public LedgerPostedListener(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${topics.ledger-posted}")
    public void onLedgerPosted(String payload) throws JsonProcessingException {
        LedgerPosted entry = objectMapper.readValue(payload, LedgerPosted.class);
        log.info("Bildirim gönderildi: tür=TRANSFER_POSTED customerId={} transferId={} tutar={} {}",
                entry.customerId(), entry.transferId(), entry.amount(), entry.currency());
    }
}
