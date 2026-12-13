package com.depmap.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Risk kuralları: seviye eşikleri, tier katsayıları ve doğrulama (Analiz Kuralları bölüm 5 ve 7). */
class RiskRulesTest {

    /** Bölüm 5 ve 7 varsayılanları: E 35, T 25, F 15, B 15, V 10; Yüksek ≥ 70, Orta ≥ 40; tier 1,0 / 0,6 / 0,3. */
    static final RiskRules DEFAULTS = new RiskRules(35, 25, 15, 15, 10, 70, 40, 1.0, 0.6, 0.3);

    @ParameterizedTest
    @CsvSource({
            "100,   YUKSEK",
            "70,    YUKSEK",
            "69.99, ORTA",
            "69,    ORTA",
            "40,    ORTA",
            "39.99, DUSUK",
            "0,     DUSUK"
    })
    void levelIsDecidedFromUnroundedScoreAtThresholds69And70(double score, RiskLevel expected) {
        assertThat(DEFAULTS.levelOf(score)).isEqualTo(expected);
    }

    @Test
    void tierFactorsFollowSection5() {
        assertThat(DEFAULTS.tierFactor(1)).isEqualTo(1.0);
        assertThat(DEFAULTS.tierFactor(2)).isEqualTo(0.6);
        assertThat(DEFAULTS.tierFactor(3)).isEqualTo(0.3);
    }

    @Test
    void tierOutsideOneToThreeIsRejected() {
        assertThatThrownBy(() -> DEFAULTS.tierFactor(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DEFAULTS.tierFactor(4)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void thresholdsComeFromRulesNotCode() {
        RiskRules strict = new RiskRules(35, 25, 15, 15, 10, 90, 60, 1.0, 0.6, 0.3);

        assertThat(strict.levelOf(75)).isEqualTo(RiskLevel.ORTA);
        assertThat(strict.levelOf(50)).isEqualTo(RiskLevel.DUSUK);
    }

    @Test
    void weightsMustSumTo100SoScoreStaysWithin0To100() {
        assertThatThrownBy(() -> new RiskRules(35, 25, 15, 15, 9, 70, 40, 1.0, 0.6, 0.3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RiskRules(45, 25, 15, 25, -10, 70, 40, 1.0, 0.6, 0.3))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalidThresholdsAreRejected() {
        assertThatThrownBy(() -> new RiskRules(35, 25, 15, 15, 10, 40, 40, 1.0, 0.6, 0.3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RiskRules(35, 25, 15, 15, 10, 101, 40, 1.0, 0.6, 0.3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RiskRules(35, 25, 15, 15, 10, 70, 0, 1.0, 0.6, 0.3))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void tierFactorsOutsideZeroToOneAreRejected() {
        assertThatThrownBy(() -> new RiskRules(35, 25, 15, 15, 10, 70, 40, 1.1, 0.6, 0.3))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RiskRules(35, 25, 15, 15, 10, 70, 40, 1.0, 0.6, -0.1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
