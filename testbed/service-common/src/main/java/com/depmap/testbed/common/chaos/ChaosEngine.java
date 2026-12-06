package com.depmap.testbed.common.chaos;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;

/**
 * Gecikme ve hata kararını tek yerde verir; HTTP filtresi ve Kafka interceptor'ı aynı kuralı paylaşır.
 */
public class ChaosEngine {

    private final ChaosSettings settings;
    /** 0-99 arası sayı üretir; testte deterministik karar için değiştirilir. */
    private final IntSupplier percentRoll;

    public ChaosEngine(ChaosSettings settings) {
        this(settings, () -> ThreadLocalRandom.current().nextInt(100));
    }

    ChaosEngine(ChaosSettings settings, IntSupplier percentRoll) {
        this.settings = settings;
        this.percentRoll = percentRoll;
    }

    /**
     * Ayarlı gecikmeyi uygular, sonra hata oranına göre {@link ChaosInjectedException} fırlatır.
     * Gecikme hatadan önce gelir: gerçek bir yavaş-sonra-çöken bağımlılığı taklit eder.
     */
    public void apply() {
        ChaosSettings.Snapshot snapshot = settings.get();
        if (snapshot.latencyMs() > 0) {
            sleep(snapshot.latencyMs());
        }
        if (snapshot.errorRatePercent() > 0 && percentRoll.getAsInt() < snapshot.errorRatePercent()) {
            throw new ChaosInjectedException(snapshot.errorRatePercent());
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
