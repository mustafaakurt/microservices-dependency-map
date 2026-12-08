package com.depmap.merge;

import static com.depmap.adapter.Source.MANUAL;
import static com.depmap.adapter.Source.STATIC;
import static com.depmap.adapter.Source.TRACE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.depmap.adapter.Source;

/**
 * Analiz Kuralları bölüm 2 kombinasyon tablosu ve bölüm 8 güven vakaları. Beklenen değerler
 * dokümandan alınmıştır; kural değerleri bölüm 2 ve 7'deki varsayılanlardır.
 */
class ConfidenceScorerTest {

    static final ConfidenceRules DOC_RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, 7);

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Instant FRESH = NOW.minus(Duration.ofHours(1));
    private static final Instant EIGHT_DAYS_AGO = NOW.minus(Duration.ofDays(8));

    private final ConfidenceScorer scorer = new ConfidenceScorer(DOC_RULES);

    private Confidence score(Set<Source> sources, Long callCount, Instant traceLastSeen) {
        return scorer.score(sources, callCount, traceLastSeen, NOW);
    }

    // --- Bölüm 2 tablosu ---

    @Test
    void staticOnlyIsThreePotential() {
        assertThat(score(EnumSet.of(STATIC), null, null)).isEqualTo(new Confidence(3, EdgeClass.POTANSIYEL));
    }

    @Test
    void staleTraceOnlyIsFourPotential() {
        assertThat(score(EnumSet.of(TRACE), 10L, EIGHT_DAYS_AGO))
                .isEqualTo(new Confidence(4, EdgeClass.POTANSIYEL));
    }

    @Test
    void traceOnlyIsSevenCertain() {
        assertThat(score(EnumSet.of(TRACE), 10L, FRESH)).isEqualTo(new Confidence(7, EdgeClass.KESIN));
    }

    @Test
    void manualOnlyIsSevenCertain() {
        assertThat(score(EnumSet.of(MANUAL), null, null)).isEqualTo(new Confidence(7, EdgeClass.KESIN));
    }

    @Test
    void traceAndStaticIsEight() {
        assertThat(score(EnumSet.of(TRACE, STATIC), 10L, FRESH)).isEqualTo(new Confidence(8, EdgeClass.KESIN));
    }

    @Test
    void traceAndStaticFrequentIsNine() {
        assertThat(score(EnumSet.of(TRACE, STATIC), 100L, FRESH)).isEqualTo(new Confidence(9, EdgeClass.KESIN));
    }

    @Test
    void allThreeIsNine() {
        assertThat(score(EnumSet.allOf(Source.class), 10L, FRESH)).isEqualTo(new Confidence(9, EdgeClass.KESIN));
    }

    @Test
    void allThreeFrequentIsTen() {
        assertThat(score(EnumSet.allOf(Source.class), 500L, FRESH)).isEqualTo(new Confidence(10, EdgeClass.KESIN));
    }

    // --- Formülün tablo dışı sonuçları ---

    @Test
    void frequencyBonusAppliesToTraceOnly() {
        // Formül: en yüksek puan + diğer kaynaklar + sıklık bonusu; bonus her kombinasyona uygulanır.
        assertThat(score(EnumSet.of(TRACE), 100L, FRESH)).isEqualTo(new Confidence(8, EdgeClass.KESIN));
    }

    @Test
    void staleTraceWithFreshStaticIsFivePotential() {
        // Bayat TRACE 4 sayılır, en yüksek kaynak ondan sonra seçilir: max(4, 3) + 1 = 5.
        assertThat(score(EnumSet.of(TRACE, STATIC), 10L, EIGHT_DAYS_AGO))
                .isEqualTo(new Confidence(5, EdgeClass.POTANSIYEL));
    }

    @Test
    void staleTraceGetsNoFrequencyBonus() {
        // Bayat sayım gözlem penceresinin dışındadır (docs/notes/C4.md).
        assertThat(score(EnumSet.of(TRACE), 1000L, EIGHT_DAYS_AGO))
                .isEqualTo(new Confidence(4, EdgeClass.POTANSIYEL));
        assertThat(score(EnumSet.allOf(Source.class), 1000L, EIGHT_DAYS_AGO))
                .isEqualTo(new Confidence(9, EdgeClass.KESIN));
    }

    @Test
    void staleTraceWithManualKeepsManualScore() {
        // max(4, 7) + 1 = 8: bayatlama yalnızca TRACE puanını düşürür, MANUAL bayatlamaz.
        assertThat(score(EnumSet.of(TRACE, MANUAL), 10L, EIGHT_DAYS_AGO))
                .isEqualTo(new Confidence(8, EdgeClass.KESIN));
    }

    @Test
    void staticAndManualIsEight() {
        assertThat(score(EnumSet.of(STATIC, MANUAL), null, null)).isEqualTo(new Confidence(8, EdgeClass.KESIN));
    }

    // --- Sınırlar ---

    @Test
    void frequencyThresholdIsInclusive() {
        assertThat(score(EnumSet.of(TRACE, STATIC), 99L, FRESH).value()).isEqualTo(8);
        assertThat(score(EnumSet.of(TRACE, STATIC), 100L, FRESH).value()).isEqualTo(9);
    }

    @Test
    void missingCallCountGivesNoBonus() {
        assertThat(score(EnumSet.of(TRACE), null, FRESH).value()).isEqualTo(7);
    }

    @Test
    void frequencyBonusNeedsTrace() {
        // callCount yalnızca TRACE'ten gelir; TRACE yoksa sayım da bonus da yoktur.
        assertThat(score(EnumSet.of(STATIC), 1000L, null).value()).isEqualTo(3);
    }

    @Test
    void exactlySevenDaysIsNotStale() {
        // "7 günden eskiyse" bayat: tam 7 gün bayat değildir.
        assertThat(score(EnumSet.of(TRACE), 10L, NOW.minus(Duration.ofDays(7))).value()).isEqualTo(7);
        assertThat(score(EnumSet.of(TRACE), 10L, NOW.minus(Duration.ofDays(7)).minusSeconds(1)).value())
                .isEqualTo(4);
    }

    @Test
    void certainThresholdIsInclusive() {
        assertThat(score(EnumSet.of(TRACE), 10L, FRESH).edgeClass()).isEqualTo(EdgeClass.KESIN);
        assertThat(score(EnumSet.of(TRACE, STATIC), 10L, EIGHT_DAYS_AGO).edgeClass())
                .isEqualTo(EdgeClass.POTANSIYEL);
    }

    // --- Değerler konfigürasyondan gelir ---

    @Test
    void scoresAndThresholdsComeFromRules() {
        ConfidenceRules custom = new ConfidenceRules(6, 5, 2, 3, 10, 3, 6);
        ConfidenceScorer customScorer = new ConfidenceScorer(custom);

        assertThat(customScorer.score(EnumSet.of(TRACE), 5L, FRESH, NOW)).isEqualTo(new Confidence(6, EdgeClass.KESIN));
        assertThat(customScorer.score(EnumSet.of(TRACE), 10L, FRESH, NOW).value()).isEqualTo(7);
        assertThat(customScorer.score(EnumSet.of(MANUAL), null, null, NOW))
                .isEqualTo(new Confidence(5, EdgeClass.POTANSIYEL));
        assertThat(customScorer.score(EnumSet.of(STATIC), null, null, NOW).value()).isEqualTo(2);
        assertThat(customScorer.score(EnumSet.of(TRACE), 5L, NOW.minus(Duration.ofDays(4)), NOW).value())
                .isEqualTo(3);
    }

    @Test
    void cappedAtTen() {
        ConfidenceRules generous = new ConfidenceRules(10, 9, 8, 4, 100, 7, 7);
        assertThat(new ConfidenceScorer(generous).score(EnumSet.allOf(Source.class), 500L, FRESH, NOW).value())
                .isEqualTo(10);
    }

    @Test
    void emptySourcesRejected() {
        assertThatThrownBy(() -> score(EnumSet.noneOf(Source.class), null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void traceWithoutLastSeenRejected() {
        assertThatThrownBy(() -> score(EnumSet.of(TRACE), 10L, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void invalidRulesRejected() {
        assertThatThrownBy(() -> new ConfidenceRules(11, 7, 3, 4, 100, 7, 7))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConfidenceRules(7, 0, 3, 4, 100, 7, 7))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConfidenceRules(7, 7, 3, 4, 0, 7, 7))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConfidenceRules(7, 7, 3, 4, 100, 0, 7))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ConfidenceRules(7, 7, 3, 4, 100, 7, 11))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
