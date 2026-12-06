package com.depmap.testbed.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** Muhasebe kaydından bildirim üretimi. */
@ExtendWith(OutputCaptureExtension.class)
class LedgerPostedListenerTest {

    // Spring Boot'un ObjectMapper'ı gibi: bilinmeyen alan hata değildir.
    private final LedgerPostedListener listener = new LedgerPostedListener(new ObjectMapper().findAndRegisterModules()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES));

    @Test
    void ledgerPostedIsNotifiedToCustomer(CapturedOutput output) throws Exception {
        // ledger'ın yazdığı biçim; bildirimin kullanmadığı alanlar da gelir.
        listener.onLedgerPosted("""
                {"entryId":"E1","transferId":"T1","customerId":"C1","fromAccountId":"A1","toAccountId":"A3",
                 "amount":10000,"currency":"TRY","postedAt":"2026-12-07T10:00:01Z"}""");

        assertThat(output.getOut()).contains("Bildirim gönderildi").contains("TRANSFER_POSTED")
                .contains("customerId=C1").contains("transferId=T1");
    }
}
