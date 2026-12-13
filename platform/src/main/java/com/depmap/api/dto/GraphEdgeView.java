package com.depmap.api.dto;

import com.depmap.merge.EdgeClass;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.Instant;
import java.util.List;

/**
 * Harita kenarı: {@code source} bağımlı olan, {@code target} bağımlı olunan servis. Metrikler ve
 * {@code lastSeen} yalnızca trace ölçümü olan CALLS kenarında dolu; CONSUMES kenarında ve ölçülmemişse null.
 *
 * @param via CONSUMES kenarında topic anahtarları, CALLS kenarında null
 */
public record GraphEdgeView(String id, String source, String target, String type, List<String> via,
        List<String> sources, int confidence, @JsonProperty("class") EdgeClass edgeClass, Long callCount,
        Double errorRate, Double p95Ms, Instant lastSeen) {
}
