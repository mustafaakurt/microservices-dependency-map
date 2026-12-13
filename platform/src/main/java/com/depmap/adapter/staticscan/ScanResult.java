package com.depmap.adapter.staticscan;

import com.depmap.adapter.RawRelation;
import java.util.List;

/**
 * Tek bir servis kökünün tarama sonucu.
 *
 * @param serviceName {@code spring.application.name}; bulunamadıysa null ve kayıt yoktur
 * @param relations servisin ham ilişki kayıtları (tekrarsız)
 * @param warnings ayrıştırılamayan yapılar
 */
public record ScanResult(String serviceName, List<RawRelation> relations, List<String> warnings) {

    public ScanResult {
        relations = List.copyOf(relations);
        warnings = List.copyOf(warnings);
    }
}
