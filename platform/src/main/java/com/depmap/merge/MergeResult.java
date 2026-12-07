package com.depmap.merge;

import java.util.List;

/**
 * Birleştirme çıktısı. Kenarlar (tip, başlangıç, bitiş) sırasıyla, uyarılar alfabetik sıralıdır;
 * böylece aynı girdi, sırası ne olursa olsun aynı sonucu verir.
 */
public record MergeResult(List<MergedEdge> edges, List<String> warnings) {

    public MergeResult {
        edges = List.copyOf(edges);
        warnings = List.copyOf(warnings);
    }
}
