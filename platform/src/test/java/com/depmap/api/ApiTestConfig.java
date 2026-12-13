package com.depmap.api;

import com.depmap.analysis.GraphMetricsCalculator;
import com.depmap.analysis.ImpactAnalyzer;
import com.depmap.analysis.RiskRules;
import com.depmap.analysis.RiskScorer;
import com.depmap.api.dto.ConfigView;
import com.depmap.graph.GraphReader;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * Web katmanı testleri için analiz servisi; kurallar Analiz Kuralları bölüm 7'deki varsayılanlardır
 * (kesin eşiği 7, SPOF oranı 0,70, derinlik 5, en büyük derinlik 10, varsayılan tier 2). /config da aynı değerleri döner.
 */
@TestConfiguration(proxyBeanMethods = false)
class ApiTestConfig {

    static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");

    @Bean
    AnalysisService analysisService(GraphReader reader) {
        return new AnalysisService(reader, new ImpactAnalyzer(7), new GraphMetricsCalculator(7, 0.70, 5),
                new RiskScorer(new RiskRules(35, 25, 15, 15, 10, 70, 40, 1.0, 0.6, 0.3), 2), 5, 10,
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Bean
    ConfigView configView() {
        return new ConfigView(
                new ConfigView.Analysis(5, 10, 7, 0.70),
                new ConfigView.Confidence(7, 7, 3, 4, 100, 7),
                new ConfigView.Risk(new ConfigView.Weights(35, 25, 15, 15, 10), new ConfigView.Levels(70, 40),
                        new ConfigView.TierFactors(1.0, 0.6, 0.3)),
                new ConfigView.Catalog(2));
    }
}
