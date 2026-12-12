package com.depmap.analysis;

import java.util.List;
import java.util.Objects;

/**
 * Etki analizi sonucu.
 *
 * @param impacted önce {@code distance}'a göre artan, sonra servis adına göre alfabetik
 * @param truncated derinlik sınırının ötesinde listeye girmemiş, etkilenebilecek servis varsa true
 */
public record ImpactResult(String changed, int depth, List<ImpactedService> impacted, boolean truncated) {

    public ImpactResult {
        Objects.requireNonNull(changed, "changed");
        impacted = List.copyOf(impacted);
    }
}
