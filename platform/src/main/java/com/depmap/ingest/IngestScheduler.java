package com.depmap.ingest;

import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Periyodik toplama. İlk tur uygulama kalktıktan {@code depmap.ingest.initial-delay} sonra, sonrakiler
 * bir önceki tur bittikten {@code depmap.ingest.interval} sonra çalışır. {@code depmap.ingest.enabled=false}
 * ile bean hiç oluşmaz (testler böyle çalışır).
 */
public class IngestScheduler {

    private static final Logger log = LoggerFactory.getLogger(IngestScheduler.class);

    private final IngestService ingest;

    public IngestScheduler(IngestService ingest) {
        this.ingest = Objects.requireNonNull(ingest, "ingest");
    }

    @Scheduled(initialDelayString = "${depmap.ingest.initial-delay}", fixedDelayString = "${depmap.ingest.interval}")
    public void run() {
        if (ingest.runNow() == TriggerResult.ALREADY_RUNNING) {
            log.info("Zamanlanmış toplama turu atlandı: istek üzerine başlatılan tur hâlâ çalışıyor");
        }
    }
}
