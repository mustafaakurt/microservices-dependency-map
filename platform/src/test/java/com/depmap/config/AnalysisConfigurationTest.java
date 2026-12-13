package com.depmap.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.depmap.api.AnalysisService;
import com.depmap.api.ApiException;
import com.depmap.api.dto.ConfigView;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.neo4j.core.Neo4jClient;

/** Derinlik üst sınırı analysis.maxDepth ayarından gelir (Analiz Kuralları bölüm 7, E4). */
class AnalysisConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Properties.class, AnalysisConfiguration.class)
            .withBean(Neo4jClient.class, () -> mock(Neo4jClient.class));

    @Test
    void configShowsDefaultMaxDepthTen() {
        runner.run(ctx -> assertThat(ctx.getBean(ConfigView.class).analysis().maxDepth()).isEqualTo(10));
    }

    @Test
    void maxDepthFromEnvironmentLimitsImpactAndIsShownInConfig() {
        runner.withPropertyValues("ANALYSIS_MAX_DEPTH=8").run(ctx -> {
            assertThat(ctx.getBean(ConfigView.class).analysis().maxDepth()).isEqualTo(8);
            AnalysisService analysis = ctx.getBean(AnalysisService.class);

            // Aralık denetimi grafı okumadan yapılır; sahte Neo4jClient'a hiç gidilmez.
            assertThatThrownBy(() -> analysis.impact("account", null, 9))
                    .isInstanceOfSatisfying(ApiException.class, e -> {
                        assertThat(e.code()).isEqualTo("INVALID_PARAMETER");
                        assertThat(e.hint()).contains("1 ile 8");
                    });
        });
    }

    @EnableConfigurationProperties(PlatformProperties.class)
    static class Properties {
    }
}
