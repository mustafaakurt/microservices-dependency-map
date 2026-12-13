package com.depmap.api.dto;

import com.depmap.analysis.RiskLevel;

/** {@code GET /criticality} satırı; {@code external} dış sistem etiketi içindir. */
public record CriticalityRow(int rank, String service, double riskScore, RiskLevel riskLevel, int certainImpact,
        int potentialImpact, int fanIn, int fanOut, double betweenness, long callVolume, boolean spofCandidate,
        boolean inCycle, String team, Integer tier, boolean external) {
}
