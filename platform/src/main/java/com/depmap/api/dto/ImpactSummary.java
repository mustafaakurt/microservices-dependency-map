package com.depmap.api.dto;

import com.depmap.analysis.RiskLevel;

/** CI/CD betiklerinin tek bakışta okuyacağı özet; risk alanları servis bağımlılık grafında yoksa null. */
public record ImpactSummary(Double riskScore, RiskLevel riskLevel, int certainCount, int potentialCount,
        int impactedTeams, boolean truncated, boolean spofCandidate, boolean inCycle) {
}
