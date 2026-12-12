package com.depmap.analysis;

import java.util.List;
import java.util.Objects;

/**
 * Bir servisin risk değerlendirmesi (Analiz Kuralları bölüm 5).
 *
 * @param riskScore 0-100; {@code riskBreakdown} puanlarının toplamı, yuvarlanmamış
 * @param riskLevel yuvarlanmamış skordan belirlenen seviye
 * @param riskBreakdown faktörler E, T, F, B, V sırasıyla
 * @param warnings veri kalitesi uyarıları (örn. eksik tier)
 */
public record RiskAssessment(String service, double riskScore, RiskLevel riskLevel, List<RiskFactor> riskBreakdown,
        List<String> warnings) {

    public RiskAssessment {
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(riskLevel, "riskLevel");
        riskBreakdown = List.copyOf(riskBreakdown);
        warnings = List.copyOf(warnings);
    }
}
