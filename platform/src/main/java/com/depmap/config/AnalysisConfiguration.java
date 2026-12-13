package com.depmap.config;

import com.depmap.analysis.GraphMetricsCalculator;
import com.depmap.analysis.ImpactAnalyzer;
import com.depmap.analysis.RiskScorer;
import com.depmap.api.AnalysisService;
import com.depmap.graph.GraphReader;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.neo4j.core.Neo4jClient;

/** Graf okuyucuyu ve analiz çekirdeğini konfigürasyondaki kurallarla kurar. */
@Configuration(proxyBeanMethods = false)
public class AnalysisConfiguration {

    @Bean
    GraphReader graphReader(Neo4jClient neo4jClient) {
        return new GraphReader(neo4jClient);
    }

    @Bean
    AnalysisService analysisService(GraphReader graphReader, PlatformProperties properties) {
        PlatformProperties.Analysis analysis = properties.analysis();
        int certainThreshold = properties.confidenceRules().certainThreshold();
        return new AnalysisService(graphReader,
                new ImpactAnalyzer(certainThreshold),
                new GraphMetricsCalculator(certainThreshold, analysis.spofImpactRatio(), analysis.defaultDepth()),
                new RiskScorer(properties.riskRules(), properties.catalog().defaultTier()),
                analysis.defaultDepth(), Clock.systemUTC());
    }
}
