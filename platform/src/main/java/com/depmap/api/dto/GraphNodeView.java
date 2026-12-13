package com.depmap.api.dto;

import com.depmap.analysis.RiskLevel;

/** Harita düğümü; {@code view=dependencies} modunda yalnızca servisler ({@code type} SERVICE). */
public record GraphNodeView(String id, String type, String label, String team, String domain, Integer tier,
        boolean external, Double riskScore, RiskLevel riskLevel, boolean inCycle, boolean spofCandidate) {
}
