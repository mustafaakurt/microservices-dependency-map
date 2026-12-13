package com.depmap.api.dto;

import com.depmap.merge.EdgeClass;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Bir {@code DEPENDS_ON} kenarının karşı ucu; sınıf depoda {@code edgeClass}, API'de {@code class}. */
public record DependencyLink(String service, String type, int confidence,
        @JsonProperty("class") EdgeClass edgeClass, List<String> sources, List<String> via) {
}
