package com.depmap.analysis;

import java.util.List;

/**
 * Servis grafının ölçümleri.
 *
 * @param services grafın tüm servisleri, servis adına göre alfabetik
 * @param cycles boyutu 1'den büyük SCC'ler; üyeler alfabetik, döngüler ilk üyeye göre alfabetik
 */
public record GraphMetrics(List<ServiceMetrics> services, List<List<String>> cycles) {

    public GraphMetrics {
        services = List.copyOf(services);
        cycles = cycles.stream().map(List::copyOf).toList();
    }
}
