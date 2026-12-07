package com.depmap.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.MergeEngine;

/** Birleştirme motorunu konfigürasyondaki güven kurallarıyla kurar. */
@Configuration(proxyBeanMethods = false)
public class MergeConfiguration {

    @Bean
    MergeEngine mergeEngine(PlatformProperties properties) {
        return new MergeEngine(new ConfidenceScorer(properties.confidenceRules()));
    }
}
