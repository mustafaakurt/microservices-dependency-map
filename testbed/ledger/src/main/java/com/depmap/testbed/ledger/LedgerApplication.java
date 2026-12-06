package com.depmap.testbed.ledger;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Muhasebe kaydı (asenkron). Tier 2, Hesap Ekibi (Test Ortamı dokümanı bölüm 1).
 * Çekirdek bankacılık sistemine kayıt (ground truth #14) bilerek kodda yoktur: o ilişki yalnızca MANUAL
 * kaynaktan (dependencies.yaml) gelmelidir. NoOutboundCallTest bunu korur.
 */
@SpringBootApplication
public class LedgerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LedgerApplication.class, args);
    }
}
