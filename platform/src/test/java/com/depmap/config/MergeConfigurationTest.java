package com.depmap.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.depmap.merge.MergeEngine;

class MergeConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class, MergeConfiguration.class);

    @Test
    void mergeEngineBeanIsCreatedFromConfiguration() {
        runner.run(ctx -> assertThat(ctx).hasSingleBean(MergeEngine.class));
    }

    @Configuration
    @EnableConfigurationProperties(PlatformProperties.class)
    static class Config {
    }
}
