package com.depmap.analysis;

import java.util.List;
import java.util.Map;

/**
 * Servis başına risk skoru (Analiz Kuralları bölüm 5). Saf fonksiyondur; graf ölçümleri ve tier
 * tablosu girdi olarak verilir.
 */
public class RiskScorer {

    public RiskScorer(RiskRules rules, int defaultTier) {
    }

    /**
     * @param tiers servis başına tier; tabloda olmayan servis için varsayılan tier kullanılır ve uyarı döner
     * @return tüm servislerin değerlendirmesi, skora göre azalan, eşitlikte servis adına göre
     */
    public List<RiskAssessment> score(GraphMetrics metrics, Map<String, Integer> tiers) {
        throw new UnsupportedOperationException("D3: henüz yazılmadı");
    }
}
