package com.depmap.merge;

import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Türetilmiş {@code DEPENDS_ON} kenarı (Mimari bölüm 3): {@code from}, {@code to}'ya bağımlıdır;
 * {@code to}'daki değişiklik {@code from}'u etkiler. Bir servis çifti için tektir.
 *
 * @param type çiftin arasında CALLS yolu varsa CALLS, yalnızca mesajlaşma varsa CONSUMES
 * @param confidence yolların en güçlüsü; Kafka yolu iki kenarın minimumudur
 * @param edgeClass {@code confidence}'tan kesin eşiğiyle çıkar
 * @param sources yolları oluşturan tüm kenarların kaynak birleşimi; sırası sabittir
 * @param via mesajlaşma yollarının topic adları, alfabetik; yalnızca CALLS ise boş
 */
public record DerivedDependency(String from, String to, RelationType type, int confidence, EdgeClass edgeClass,
        Set<Source> sources, List<String> via) {

    public DerivedDependency {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(edgeClass, "edgeClass");
        Objects.requireNonNull(sources, "sources");
        Objects.requireNonNull(via, "via");
        if (sources.isEmpty()) {
            throw new IllegalArgumentException("sources boş olamaz");
        }
        sources = Collections.unmodifiableSet(EnumSet.copyOf(sources));
        via = List.copyOf(via);
    }
}
