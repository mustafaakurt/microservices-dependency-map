package com.depmap.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import com.depmap.analysis.RiskRules;
import com.depmap.merge.ConfidenceRules;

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
                        "TEMPO_MOST_RECENT=false",
                        "TEMPO_TIMEOUT=20s",
                        "STATIC_SCAN_ROOTS=/repos/orders,/repos/all",
                        "SERVICES_YAML_PATH=/cfg/services.yaml",
                        "DEPENDENCIES_YAML_PATH=/cfg/dependencies.yaml",
                        "CATALOG_DEFAULT_TIER=3",
                        "ANALYSIS_DEFAULT_DEPTH=3",
                        "INGEST_INTERVAL=30s",
                        "INGEST_INITIAL_DELAY=1m",
                        "INGEST_ENABLED=true",
                        "ANALYSIS_CERTAIN_THRESHOLD=6",
                        "CONFIDENCE_TRACE_SCORE=6",
                        "CONFIDENCE_MANUAL_SCORE=5",
                        "CONFIDENCE_STATIC_SCORE=2",
                        "CONFIDENCE_STALE_TRACE_SCORE=3",
                        "CONFIDENCE_FREQUENCY_THRESHOLD=50",
                        "CONFIDENCE_STALE_DAYS=14",
                        "NEO4J_URI=bolt://graph:7687",
                        "NEO4J_USERNAME=depmap",
                        "NEO4J_PASSWORD=secret-from-env")
                .run(ctx -> {
                    PlatformProperties p = ctx.getBean(PlatformProperties.class);
                    assertThat(p.tempo().url()).isEqualTo("http://tempo.example:3200");
                    assertThat(p.tempo().lookback()).isEqualTo(Duration.ofHours(1));
                    assertThat(p.tempo().searchLimit()).isEqualTo(1000);
                    assertThat(p.tempo().mostRecent()).isFalse();
                    assertThat(p.tempo().timeout()).isEqualTo(Duration.ofSeconds(20));
                    assertThat(p.staticScan().roots()).containsExactly(Path.of("/repos/orders"), Path.of("/repos/all"));
                    assertThat(p.catalog().servicesFile()).isEqualTo(Path.of("/cfg/services.yaml"));
                    assertThat(p.catalog().dependenciesFile()).isEqualTo(Path.of("/cfg/dependencies.yaml"));
                    assertThat(p.catalog().defaultTier()).isEqualTo(3);
                    assertThat(p.analysis().defaultDepth()).isEqualTo(3);
                    assertThat(p.ingest().interval()).isEqualTo(Duration.ofSeconds(30));
                    assertThat(p.ingest().initialDelay()).isEqualTo(Duration.ofMinutes(1));
                    assertThat(p.ingest().enabled()).isTrue();
                    assertThat(p.confidenceRules()).isEqualTo(new ConfidenceRules(6, 5, 2, 3, 50, 14, 6));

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
    void staticScanRootsHaveNoDefault() {
        // Genellik kuralı: test ortamı yolu varsayılan yapılmaz; compose ve .env.example verir.
        runner.run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).staticScan().roots()).isEmpty());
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
    void tempoSearchAsksForMostRecentTracesByDefault() {
        // Sınır dolduğunda Tempo aksi halde pencerenin eski bir dilimini döndürür (C8 gözlemi).
        runner.run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).tempo().mostRecent()).isTrue());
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

    @Test
    void confidenceDefaultsMatchAnalysisRulesSections2And7() {
        runner.run(ctx -> {
            PlatformProperties p = ctx.getBean(PlatformProperties.class);
            // TRACE 7, MANUAL 7, STATIC 3, bayat TRACE 4; sıklık 100, bayatlama 7 gün, kesin eşiği 7.
            assertThat(p.confidenceRules()).isEqualTo(new ConfidenceRules(7, 7, 3, 4, 100, 7, 7));
        });
    }

    @Test
    void invalidConfidenceSettingsFailStartup() {
        runner.withPropertyValues("CONFIDENCE_TRACE_SCORE=11").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("CONFIDENCE_STATIC_SCORE=0").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("CONFIDENCE_FREQUENCY_THRESHOLD=0").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("CONFIDENCE_STALE_DAYS=0").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("ANALYSIS_CERTAIN_THRESHOLD=0").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void riskDefaultsMatchAnalysisRulesSections5And7() {
        runner.run(ctx -> {
            PlatformProperties p = ctx.getBean(PlatformProperties.class);
            // E 35, T 25, F 15, B 15, V 10; Yüksek ≥ 70, Orta ≥ 40; tier 1,0 / 0,6 / 0,3.
            assertThat(p.riskRules()).isEqualTo(new RiskRules(35, 25, 15, 15, 10, 70, 40, 1.0, 0.6, 0.3));
        });
    }

    @Test
    void riskSettingsComeFromEnvironment() {
        runner.withPropertyValues(
                        "RISK_WEIGHT_IMPACT=40",
                        "RISK_WEIGHT_TIER=20",
                        "RISK_WEIGHT_FAN_IN=10",
                        "RISK_WEIGHT_BETWEENNESS=20",
                        "RISK_WEIGHT_CALL_VOLUME=10",
                        "RISK_LEVEL_HIGH=80",
                        "RISK_LEVEL_MEDIUM=50",
                        "RISK_TIER1_FACTOR=0.9",
                        "RISK_TIER2_FACTOR=0.5",
                        "RISK_TIER3_FACTOR=0.2")
                .run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).riskRules())
                        .isEqualTo(new RiskRules(40, 20, 10, 20, 10, 80, 50, 0.9, 0.5, 0.2)));
    }

    @Test
    void invalidRiskSettingsFailStartup() {
        runner.withPropertyValues("RISK_WEIGHT_IMPACT=36").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("RISK_LEVEL_MEDIUM=70").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("RISK_TIER1_FACTOR=1.5").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void spofImpactRatioDefaultsToAnalysisRulesSection7AndComesFromEnvironment() {
        runner.run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).analysis().spofImpactRatio())
                .isEqualTo(0.70));
        runner.withPropertyValues("SPOF_IMPACT_RATIO=0.5")
                .run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).analysis().spofImpactRatio())
                        .isEqualTo(0.5));
    }

    @Test
    void spofImpactRatioOutsideRangeFailsStartup() {
        runner.withPropertyValues("SPOF_IMPACT_RATIO=0").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("SPOF_IMPACT_RATIO=1.5").run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void maxDepthDefaultsToTenAndComesFromEnvironment() {
        runner.run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).analysis().maxDepth()).isEqualTo(10));
        runner.withPropertyValues("ANALYSIS_MAX_DEPTH=8")
                .run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).analysis().maxDepth()).isEqualTo(8));
    }

    @Test
    void invalidMaxDepthFailsStartup() {
        runner.withPropertyValues("ANALYSIS_MAX_DEPTH=0").run(ctx -> assertThat(ctx).hasFailed());
        // Varsayılan derinlik izin verilen aralığın dışında kalamaz.
        runner.withPropertyValues("ANALYSIS_MAX_DEPTH=4").run(ctx -> assertThat(ctx).hasFailed());
        runner.withPropertyValues("ANALYSIS_MAX_DEPTH=4", "ANALYSIS_DEFAULT_DEPTH=4")
                .run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    void corsAllowedOriginsDefaultToLocalUiAndComeFromEnvironment() {
        runner.run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).api().corsAllowedOrigins())
                .containsExactly("http://localhost:5173"));
        runner.withPropertyValues("CORS_ALLOWED_ORIGINS=https://ui.example,http://localhost:3000")
                .run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).api().corsAllowedOrigins())
                        .containsExactly("https://ui.example", "http://localhost:3000"));
        runner.withPropertyValues("CORS_ALLOWED_ORIGINS=")
                .run(ctx -> assertThat(ctx.getBean(PlatformProperties.class).api().corsAllowedOrigins()).isEmpty());
    }

    @Configuration
    @EnableConfigurationProperties(PlatformProperties.class)
    static class Config {
    }
}
