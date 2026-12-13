package com.depmap.analysis;

import java.util.Objects;

/**
 * Risk skorunun bir faktörü (Analiz Kuralları bölüm 5, REST API {@code riskBreakdown[]}). Değerler
 * yuvarlanmadan tutulur; gösterim için yuvarlama API katmanının işidir.
 *
 * @param factor faktör kodu: E, T, F, B veya V
 * @param name faktörün okunur adı
 * @param raw 0-1 arasına normalize edilmiş ham değer
 * @param weight faktörün ağırlığı
 * @param points skora katkı: {@code raw × weight}
 */
public record RiskFactor(String factor, String name, double raw, int weight, double points) {

    public RiskFactor {
        Objects.requireNonNull(factor, "factor");
        Objects.requireNonNull(name, "name");
    }
}
