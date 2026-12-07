package com.depmap.config;

import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.MergeEngine;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Birleştirme motorunu ve DEPENDS_ON türetmesini konfigürasyondaki güven kurallarıyla kurar. */
@Configuration(proxyBeanMethods = false)
public class MergeConfiguration {

    @Bean
    ConfidenceScorer confidenceScorer(PlatformProperties properties) {
        return new ConfidenceScorer(properties.confidenceRules());
    }

    @Bean
    MergeEngine mergeEngine(ConfidenceScorer confidenceScorer) {
        return new MergeEngine(confidenceScorer);
    }

    @Bean
    DependencyDeriver dependencyDeriver(PlatformProperties properties) {
        return new DependencyDeriver(properties.confidenceRules().certainThreshold());
    }
}
