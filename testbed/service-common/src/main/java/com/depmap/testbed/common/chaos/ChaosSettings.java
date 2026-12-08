package com.depmap.testbed.common.chaos;

import java.util.concurrent.atomic.AtomicReference;

/**
 * Servisin anlık chaos ayarı. İstek thread'leri ile admin ucu aynı anda eriştiği için
 * iki alan tek bir değişmez nesne olarak atomik değiştirilir; yarım güncelleme görülmez.
 */
public class ChaosSettings {

    public record Snapshot(long latencyMs, int errorRatePercent) {
        public static final Snapshot NONE = new Snapshot(0, 0);
    }

    private final AtomicReference<Snapshot> current = new AtomicReference<>(Snapshot.NONE);

    public Snapshot get() {
        return current.get();
    }

    public Snapshot update(long latencyMs, int errorRatePercent) {
        Snapshot next = new Snapshot(latencyMs, errorRatePercent);
        current.set(next);
        return next;
    }
}
