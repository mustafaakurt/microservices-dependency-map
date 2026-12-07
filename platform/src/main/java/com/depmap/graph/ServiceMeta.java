package com.depmap.graph;

import java.util.Objects;

/**
 * Service düğümüne yazılacak katalog meta verisi (Mimari bölüm 7). Graf paketi katalog adapter'ını
 * bilmesin diye düz kayıttır; team, domain ve contact boş olabilir.
 */
public record ServiceMeta(String name, String team, String domain, String contact, int tier, boolean external) {

    public ServiceMeta {
        Objects.requireNonNull(name, "name");
    }
}
