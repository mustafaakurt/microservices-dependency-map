package com.depmap.api.dto;

import java.util.List;

/** Boyutu 1'den büyük SCC: üyeleri (alfabetik) ve üyeler arasındaki kenarlar. */
public record CycleView(int id, List<String> services, List<GraphEdgeView> edges) {
}
