package com.depmap.config;

import com.depmap.analysis.GraphMetricsCalculator;
import com.depmap.analysis.ImpactAnalyzer;
import com.depmap.analysis.RiskScorer;
import com.depmap.api.AnalysisService;
import com.depmap.api.dto.ConfigView;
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
                analysis.defaultDepth(), analysis.maxDepth(), Clock.systemUTC());
    }

    /** {@code GET /config} cevabı; ayarlar açılışta doğrulandığı için bir kez kurulur. */
    @Bean
    ConfigView configView(PlatformProperties properties) {
        PlatformProperties.Analysis analysis = properties.analysis();
        PlatformProperties.Confidence confidence = properties.confidence();
        PlatformProperties.Risk risk = properties.risk();
        return new ConfigView(
                new ConfigView.Analysis(analysis.defaultDepth(), analysis.maxDepth(),
                        analysis.certainThreshold(), analysis.spofImpactRatio()),
                new ConfigView.Confidence(confidence.traceScore(), confidence.manualScore(), confidence.staticScore(),
                        confidence.staleTraceScore(), confidence.frequencyThreshold(), confidence.staleDays()),
                new ConfigView.Risk(
                        new ConfigView.Weights(risk.weights().impact(), risk.weights().tier(), risk.weights().fanIn(),
                                risk.weights().betweenness(), risk.weights().callVolume()),
                        new ConfigView.Levels(risk.levels().high(), risk.levels().medium()),
                        new ConfigView.TierFactors(risk.tierFactors().tier1(), risk.tierFactors().tier2(),
                                risk.tierFactors().tier3())),
                new ConfigView.Catalog(properties.catalog().defaultTier()));
    }
}
