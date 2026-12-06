package com.depmap.testbed.common.chaos;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Hata kararının sınırları: zar değeri oranın altındaysa hata, eşit veya üstündeyse geçer. */
class ChaosEngineTest {

    private final ChaosSettings settings = new ChaosSettings();

    @Test
    void rollBelowRateFails() {
        settings.update(0, 50);
        ChaosEngine engine = new ChaosEngine(settings, () -> 49);

        assertThatThrownBy(engine::apply).isInstanceOf(ChaosInjectedException.class);
    }

    @Test
    void rollAtRatePasses() {
        settings.update(0, 50);
        ChaosEngine engine = new ChaosEngine(settings, () -> 50);

        assertThatCode(engine::apply).doesNotThrowAnyException();
    }

    @Test
    void hundredPercentFailsEvenOnHighestRoll() {
        settings.update(0, 100);
        ChaosEngine engine = new ChaosEngine(settings, () -> 99);

        assertThatThrownBy(engine::apply).isInstanceOf(ChaosInjectedException.class);
    }

    @Test
    void zeroPercentPassesEvenOnLowestRoll() {
        settings.update(0, 0);
        ChaosEngine engine = new ChaosEngine(settings, () -> 0);

        assertThatCode(engine::apply).doesNotThrowAnyException();
    }
}
