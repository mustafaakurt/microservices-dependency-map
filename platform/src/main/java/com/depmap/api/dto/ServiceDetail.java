package com.depmap.api.dto;

import com.depmap.analysis.RiskLevel;
import java.util.List;

/** {@code GET /services/{name}} yanıtı. */
public record ServiceDetail(String name, String team, String domain, String contact, Integer tier,
        boolean external, Double riskScore, RiskLevel riskLevel, List<DependencyLink> dependsOn,
        List<DependencyLink> dependents, List<EndpointView> endpoints, TopicView topics, CallMetricsView metrics) {
}
