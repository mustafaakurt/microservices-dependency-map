package com.depmap.merge;

import java.util.Collection;
import java.util.List;

/**
 * Gözlenen kenarlardan {@code DEPENDS_ON} türetir (Mimari bölüm 3). Saf fonksiyondur; kesin eşiği
 * konfigürasyondan gelir.
 */
public class DependencyDeriver {

    private final int certainThreshold;

    public DependencyDeriver(int certainThreshold) {
        this.certainThreshold = certainThreshold;
    }

    /** Sonuç (from, to) sırasıyla döner. */
    public List<DerivedDependency> derive(Collection<MergedEdge> edges) {
        throw new UnsupportedOperationException("C5: henüz yazılmadı");
    }
}
