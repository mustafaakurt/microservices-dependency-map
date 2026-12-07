package com.depmap.merge;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

import com.depmap.adapter.Source;

/**
 * Kenar güven skoru (Analiz Kuralları bölüm 2):
 * {@code en yüksek kaynak puanı + diğer her farklı kaynak için +1 + sıklık bonusu}, üst sınır 10.
 */
public final class ConfidenceScorer {

    /** Skalanın tanımı (1-10); ayar değil. */
    static final int MAX_CONFIDENCE = 10;

    private final ConfidenceRules rules;

    public ConfidenceScorer(ConfidenceRules rules) {
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    /**
     * @param sources kenarı doğrulayan kaynaklar (boş olamaz)
     * @param callCount TRACE kayıtlarındaki toplam çağrı; ölçülmediyse null
     * @param traceLastSeen yalnızca TRACE kayıtlarının en yeni gözlemi; TRACE varsa zorunlu
     * @param now bayatlığın ölçüldüğü an
     */
    public Confidence score(Set<Source> sources, Long callCount, Instant traceLastSeen, Instant now) {
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(now, "now");
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("sources boş olamaz");
        }
        boolean hasTrace = sources.contains(Source.TRACE);
        if (hasTrace && traceLastSeen == null) {
            throw new IllegalArgumentException("TRACE kaynağı için traceLastSeen gerekli");
        }
        boolean staleTrace = hasTrace && isStale(traceLastSeen, now);

        // Bayat TRACE puanı en yüksek kaynak seçilmeden önce uygulanır: bayat TRACE + STATIC = max(4, 3) + 1.
        int highest = 0;
        for (Source source : sources) {
            highest = Math.max(highest, pointsOf(source, staleTrace));
        }
        int value = highest + (sources.size() - 1);
        // Bayat sayım gözlem penceresinin dışında kalır; sıklığın kanıtı sayılmaz.
        if (hasTrace && !staleTrace && callCount != null && callCount >= rules.frequencyThreshold()) {
            value++;
        }
        value = Math.min(value, MAX_CONFIDENCE);

        EdgeClass edgeClass = value >= rules.certainThreshold() ? EdgeClass.KESIN : EdgeClass.POTANSIYEL;
        return new Confidence(value, edgeClass);
    }

    private boolean isStale(Instant traceLastSeen, Instant now) {
        return Duration.between(traceLastSeen, now).compareTo(Duration.ofDays(rules.staleDays())) > 0;
    }

    private int pointsOf(Source source, boolean staleTrace) {
        switch (source) {
            case TRACE:
                return staleTrace ? rules.staleTraceScore() : rules.traceScore();
            case MANUAL:
                return rules.manualScore();
            case STATIC:
                return rules.staticScore();
            default:
                throw new IllegalArgumentException("bilinmeyen kaynak: " + source);
        }
    }
}
