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

    /** Yuvarlanmamış skorun seviyesi. */
    public RiskLevel levelOf(double score) {
        throw new UnsupportedOperationException("D3: henüz yazılmadı");
    }

    /** Tier'ın 0-1 arası T faktörü değeri. */
    public double tierFactor(int tier) {
        throw new UnsupportedOperationException("D3: henüz yazılmadı");
    }
}
