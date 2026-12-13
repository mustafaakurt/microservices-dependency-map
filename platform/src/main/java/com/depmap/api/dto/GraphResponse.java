package com.depmap.api.dto;

import java.time.Instant;
import java.util.List;

/** {@code GET /graph}: Cytoscape.js'in beklediği düğüm ve kenar listesi. */
public record GraphResponse(List<GraphNodeView> nodes, List<GraphEdgeView> edges, Instant generatedAt) {
}
