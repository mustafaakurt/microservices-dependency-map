package com.depmap.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

/** application.yml'deki ${ORTAM_DEGISKENI:varsayilan} eşlemesinin doğru bağlandığını sınar. */
class PlatformPropertiesTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class);

    @Test
    void environmentVariablesOverrideEverySetting() {
        runner.withPropertyValues(
                        "TEMPO_URL=http://tempo.example:3200",
                        "TEMPO_LOOKBACK=1h",
                        "TEMPO_SEARCH_LIMIT=1000",
                        "TEMPO_TIMEOUT=20s",
                        "STATIC_REPO_ROOT=/repos",
                        "SERVICES_YAML_PATH=/cfg/services.yaml",
                        "DEPENDENCIES_YAML_PATH=/cfg/dependencies.yaml",
                        "CATALOG_DEFAULT_TIER=3",
                        "ANALYSIS_DEFAULT_DEPTH=3",
                        "INGEST_INTERVAL=30s",
                        "NEO4J_URI=bolt://graph:7687",
                        "NEO4J_USERNAME=depmap",
                        "NEO4J_PASSWORD=secret-from-env")
                .run(ctx -> {
                    PlatformProperties p = ctx.getBean(PlatformProperties.class);
                    assertThat(p.tempo().url()).isEqualTo("http://tempo.example:3200");
                    assertThat(p.tempo().lookback()).isEqualTo(Duration.ofHours(1));
                    assertThat(p.tempo().searchLimit()).isEqualTo(1000);
                    assertThat(p.tempo().timeout()).isEqualTo(Duration.ofSeconds(20));
                    assertThat(p.staticScan().repoRoot()).isEqualTo(Path.of("/repos"));
                    assertThat(p.catalog().servicesFile()).isEqualTo(Path.of("/cfg/services.yaml"));
                    assertThat(p.catalog().dependenciesFile()).isEqualTo(Path.of("/cfg/dependencies.yaml"));
                    assertThat(p.catalog().defaultTier()).isEqualTo(3);
                    assertThat(p.analysis().defaultDepth()).isEqualTo(3);
                    assertThat(p.ingest().interval()).isEqualTo(Duration.ofSeconds(30));

                    assertThat(ctx.getEnvironment().getProperty("spring.neo4j.uri")).isEqualTo("bolt://graph:7687");
                    assertThat(ctx.getEnvironment().getProperty("spring.neo4j.authentication.username"))
                            .isEqualTo("depmap");
                    assertThat(ctx.getEnvironment().getProperty("spring.neo4j.authentication.password"))
                            .isEqualTo("secret-from-env");
                });
    }

    @Test
    void defaultDepthIsFiveAndPasswordHasNoDefault() {
        runner.run(ctx -> {
            PlatformProperties p = ctx.getBean(PlatformProperties.class);
            assertThat(p.analysis().defaultDepth()).isEqualTo(5);
            assertThat(ctx.getEnvironment().getProperty("spring.neo4j.authentication.password")).isEmpty();
        });
    }

    @Test
    void catalogDefaultsPointToRepoRootConfigAndTierTwo() {
        runner.run(ctx -> {
            PlatformProperties p = ctx.getBean(PlatformProperties.class);
            assertThat(p.catalog().servicesFile()).isEqualTo(Path.of("config/services.yaml"));
            assertThat(p.catalog().dependenciesFile()).isEqualTo(Path.of("config/dependencies.yaml"));
            assertThat(p.catalog().defaultTier()).isEqualTo(2);
        });
    }

    @Test
    void tempoSearchLimitDefaultsTo500() {
        // Sıklık bonusu callCount >= 100 kuralına dayanır; küçük limit bonusu hiç tetiklenmez kılar.
        runner.run(ctx -> {
            PlatformProperties p = ctx.getBean(PlatformProperties.class);
            assertThat(p.tempo().searchLimit()).isEqualTo(500);
            assertThat(p.tempo().timeout()).isEqualTo(Duration.ofSeconds(10));
        });
    }

    @Test
    void invalidTempoSearchSettingsFailStartup() {
        runner.withPropertyValues("TEMPO_SEARCH_LIMIT=0").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("TEMPO_TIMEOUT=0s").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void defaultTierOutsideRangeFailsStartup() {
        runner.withPropertyValues("CATALOG_DEFAULT_TIER=0").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("CATALOG_DEFAULT_TIER=4").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void invalidDepthFailsStartup() {
        runner.withPropertyValues("ANALYSIS_DEFAULT_DEPTH=0")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Configuration
    @EnableConfigurationProperties(PlatformProperties.class)
    static class Config {
    }
}
