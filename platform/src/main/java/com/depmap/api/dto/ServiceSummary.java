package com.depmap.api.dto;

import com.depmap.analysis.RiskLevel;

/** {@code GET /services} satırı; risk alanları servis bağımlılık grafında yoksa null. */
public record ServiceSummary(String name, String team, String domain, Integer tier, boolean external,
        Double riskScore, RiskLevel riskLevel) {
}
