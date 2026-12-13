package com.depmap.analysis;

/**
 * Risk skoru kuralları (Analiz Kuralları bölüm 5 ve 7): faktör ağırlıkları, seviye eşikleri ve tier
 * katsayıları. Değerler konfigürasyondan gelir; kodda varsayılan yoktur. Eksik tier için kullanılacak
 * varsayılan tier burada değil, {@code catalog.defaultTier} ayarındadır.
 *
 * @param impactWeight E: etki alanı ağırlığı
 * @param tierWeight T: tier ağırlığı
 * @param fanInWeight F: fan-in ağırlığı
 * @param betweennessWeight B: betweenness ağırlığı
 * @param callVolumeWeight V: çağrı hacmi ağırlığı
 * @param highThreshold bu skora ulaşan YUKSEK
 * @param mediumThreshold bu skora ulaşan (YUKSEK değilse) ORTA, altı DUSUK
 * @param tier1Factor tier 1'in T faktörü değeri
 * @param tier2Factor tier 2'nin T faktörü değeri
 * @param tier3Factor tier 3'ün T faktörü değeri
 */
public record RiskRules(int impactWeight, int tierWeight, int fanInWeight, int betweennessWeight,
        int callVolumeWeight, double highThreshold, double mediumThreshold, double tier1Factor, double tier2Factor,
        double tier3Factor) {

    public RiskRules {
        int[] weights = {impactWeight, tierWeight, fanInWeight, betweennessWeight, callVolumeWeight};
        int sum = 0;
        for (int w : weights) {
            if (w < 0) {
                throw new IllegalArgumentException("risk ağırlıkları negatif olamaz: " + w);
            }
            sum += w;
        }
        // Faktörler 0-1 arası olduğundan skor ancak ağırlık toplamı 100 iken 0-100 aralığında kalır.
        if (sum != 100) {
            throw new IllegalArgumentException("risk ağırlıklarının toplamı 100 olmalı: " + sum);
        }
        if (!(mediumThreshold > 0 && mediumThreshold < highThreshold && highThreshold <= 100)) {
            throw new IllegalArgumentException(
                    "risk eşikleri 0 < orta < yüksek <= 100 olmalı: orta " + mediumThreshold + ", yüksek " + highThreshold);
        }
        for (double factor : new double[] {tier1Factor, tier2Factor, tier3Factor}) {
            if (!(factor >= 0 && factor <= 1)) {
                throw new IllegalArgumentException("tier katsayısı 0-1 arasında olmalı: " + factor);
            }
        }
    }

    /** Yuvarlanmamış skorun seviyesi. */
    public RiskLevel levelOf(double score) {
        if (score >= highThreshold) {
            return RiskLevel.YUKSEK;
        }
        return score >= mediumThreshold ? RiskLevel.ORTA : RiskLevel.DUSUK;
    }

    /** Tier'ın 0-1 arası T faktörü değeri. */
    public double tierFactor(int tier) {
        switch (tier) {
            case 1:
                return tier1Factor;
            case 2:
                return tier2Factor;
            case 3:
                return tier3Factor;
            default:
                throw new IllegalArgumentException("tier 1-3 arasında olmalı: " + tier);
        }
    }
}
