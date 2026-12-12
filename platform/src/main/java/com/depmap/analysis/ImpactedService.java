package com.depmap.analysis;

import java.util.List;
import java.util.Objects;

import com.depmap.merge.EdgeClass;

/**
 * Değişiklikten etkilenen bir servis (Analiz Kuralları bölüm 3).
 *
 * @param distance değişen servise en kısa {@code DEPENDS_ON} zinciri uzunluğu; 1 doğrudan etkidir
 * @param strength derinlik sınırı içindeki yolların en iyisinin en zayıf kenar güveni
 * @param impactClass {@code strength} kesin eşiğine ulaşıyorsa KESIN
 * @param path {@code strength}'i veren yol, bağımlılık yönünde: etkilenenden değişene
 */
public record ImpactedService(String service, int distance, int strength, EdgeClass impactClass, List<String> path) {

    public ImpactedService {
        Objects.requireNonNull(service, "service");
        Objects.requireNonNull(impactClass, "impactClass");
        path = List.copyOf(path);
    }
}
