package com.depmap.analysis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Servis başına risk skoru (Analiz Kuralları bölüm 5). Saf fonksiyondur; graf ölçümleri ve tier
 * tablosu girdi olarak verilir.
 *
 * <p>Puanlar ve skor yuvarlanmadan tutulur ve seviye yuvarlanmamış skordan belirlenir; böylece faktör
 * puanlarının toplamı skora tam eşit kalır. Gösterim için yuvarlama API katmanının işidir.
 */
public class RiskScorer {

    private final RiskRules rules;
    private final int defaultTier;

    /** @param defaultTier tier'ı bilinmeyen servis için kullanılacak tier ({@code catalog.defaultTier}) */
    public RiskScorer(RiskRules rules, int defaultTier) {
        this.rules = Objects.requireNonNull(rules, "rules");
        rules.tierFactor(defaultTier);
        this.defaultTier = defaultTier;
    }

    /**
     * @param tiers servis başına tier; tabloda olmayan servis için varsayılan tier kullanılır ve uyarı döner
     * @return tüm servislerin değerlendirmesi, skora göre azalan, eşitlikte servis adına göre
     */
    public List<RiskAssessment> score(GraphMetrics metrics, Map<String, Integer> tiers) {
        Objects.requireNonNull(metrics, "metrics");
        Objects.requireNonNull(tiers, "tiers");

        List<ServiceMetrics> services = metrics.services();
        int others = services.size() - 1;
        double maxBetweenness = 0;
        long maxCallVolume = 0;
        for (ServiceMetrics s : services) {
            maxBetweenness = Math.max(maxBetweenness, s.betweenness());
            maxCallVolume = Math.max(maxCallVolume, s.callVolume());
        }

        List<RiskAssessment> result = new ArrayList<>();
        for (ServiceMetrics s : services) {
            List<String> warnings = new ArrayList<>();
            Integer tier = tiers.get(s.service());
            if (tier == null) {
                tier = defaultTier;
                warnings.add("'" + s.service() + "' için tier bilinmiyor; varsayılan tier " + defaultTier
                        + " kullanıldı");
            }

            List<RiskFactor> breakdown = List.of(
                    factor("E", "Etki alani",
                            ratio(s.certainImpact() + 0.5 * s.potentialImpact(), others), rules.impactWeight()),
                    factor("T", "Tier", rules.tierFactor(tier), rules.tierWeight()),
                    factor("F", "Fan-in", ratio(s.fanIn(), others), rules.fanInWeight()),
                    factor("B", "Betweenness", ratio(s.betweenness(), maxBetweenness), rules.betweennessWeight()),
                    factor("V", "Cagri hacmi", ratio(s.callVolume(), maxCallVolume), rules.callVolumeWeight()));

            double score = 0;
            for (RiskFactor f : breakdown) {
                score += f.points();
            }
            result.add(new RiskAssessment(s.service(), score, rules.levelOf(score), breakdown, warnings));
        }

        result.sort(Comparator.comparingDouble(RiskAssessment::riskScore).reversed()
                .thenComparing(RiskAssessment::service));
        return result;
    }

    private static RiskFactor factor(String code, String name, double raw, int weight) {
        return new RiskFactor(code, name, raw, weight, raw * weight);
    }

    /** Payda 0 ise (tek servis, betweenness yok, trace yok) faktör 0'dır. */
    private static double ratio(double value, double max) {
        return max > 0 ? value / max : 0;
    }
}
