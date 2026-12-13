package com.depmap.api.dto;

import com.depmap.merge.EdgeClass;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/** Etkilenen servis ve sahiplik bilgisi; sahiplik alanları grafta yoksa null. */
public record ImpactedItem(String service, int distance, int strength,
        @JsonProperty("class") EdgeClass impactClass, List<String> path, String team, String domain,
        String contact, Integer tier) {
}
