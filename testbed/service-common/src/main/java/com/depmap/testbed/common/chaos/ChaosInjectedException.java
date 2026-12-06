package com.depmap.testbed.common.chaos;

/** Chaos ile bilerek üretilen hata; gerçek bir arızadan ayırt edilebilsin diye ayrı tip. */
public class ChaosInjectedException extends RuntimeException {

    public ChaosInjectedException(int errorRatePercent) {
        super("Chaos ile enjekte edilen hata (errorRatePercent=" + errorRatePercent + ")");
    }
}
