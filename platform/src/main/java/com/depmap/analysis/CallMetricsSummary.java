package com.depmap.analysis;

import com.depmap.adapter.RelationMetrics;
import java.util.Collection;
import java.util.Objects;

/**
 * Bir servise gelen çağrıların birleştirilmiş metrikleri (API sözleşmesi bölüm 3). Trace yoksa alanlar
 * null'dır, sıfır değil: null "ölçülmedi" demektir.
 *
 * @param callCount gelen çağrıların toplamı
 * @param errorRate kenar hata oranlarının callCount ile ağırlıklı ortalaması; hiç çağrı sayılmadıysa null
 * @param p95Ms kenarların en yüksek p95 değeri
 */
public record CallMetricsSummary(Long callCount, Double errorRate, Double p95Ms) {

    /** @param incoming servise gelen servis-servis çağrı kenarlarının metrikleri; callCount'u olmayan kenar sayılmaz */
    public static CallMetricsSummary of(Collection<RelationMetrics> incoming) {
        Objects.requireNonNull(incoming, "incoming");
        boolean traced = false;
        long callCount = 0;
        double weightedErrors = 0;
        long weight = 0;
        Double p95 = null;
        for (RelationMetrics m : incoming) {
            if (m.callCount() == null) {
                continue;
            }
            traced = true;
            callCount += m.callCount();
            if (m.errorRate() != null) {
                weightedErrors += m.errorRate() * m.callCount();
                weight += m.callCount();
            }
            // Yüzdelikler ortalanamaz; birleşik p95 en kötü kenardan aşağı olamaz.
            if (m.p95Millis() != null && (p95 == null || m.p95Millis() > p95)) {
                p95 = m.p95Millis();
            }
        }
        if (!traced) {
            return new CallMetricsSummary(null, null, null);
        }
        return new CallMetricsSummary(callCount, weight > 0 ? weightedErrors / weight : null, p95);
    }
}
