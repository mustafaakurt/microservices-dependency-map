package com.depmap.api.dto;

import java.time.Instant;
import java.util.List;

/** {@code GET /impact} yanıtı (API sözleşmesi bölüm 3). */
public record ImpactResponse(String service, String endpoint, int depth, String granularity, ImpactSummary summary,
        List<ImpactedItem> impacted, List<TeamGroup> teams, List<RiskFactorView> riskBreakdown,
        List<String> warnings, Instant generatedAt) {
}
