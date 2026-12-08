package com.depmap.config;

import static com.depmap.testsupport.CatalogFixtures.path;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import com.depmap.adapter.catalog.CatalogValidationException;
import com.depmap.adapter.catalog.ServiceCatalog;
import com.depmap.adapter.manual.ManualAdapter;

/** Katalog dosyaları açılışta yüklenir; geçersiz dosya uygulamayı başlatmaz. */
class CatalogStartupTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(Config.class);

    @Test
    void validFilesAreLoadedAtStartup() {
        withFiles("valid/services.yaml", "valid/dependencies.yaml").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            ServiceCatalog catalog = ctx.getBean(ServiceCatalog.class);
            assertThat(catalog.find("alpha-service")).hasValueSatisfying(s -> assertThat(s.name()).isEqualTo("alpha"));
            assertThat(catalog.tierOf("bilinmeyen")).isEqualTo(2);
            assertThat(ctx.getBean(ManualAdapter.class).collect()).hasSize(2);
        });
    }

    @Test
    void defaultTierIsConfigurable() {
        withFiles("valid/services.yaml", "valid/dependencies.yaml")
                .withPropertyValues("CATALOG_DEFAULT_TIER=3")
                .run(ctx -> assertThat(ctx.getBean(ServiceCatalog.class).tierOf("bilinmeyen")).isEqualTo(3));
    }

    @Test
    void defaultTierOutsideRangeFailsStartup() {
        withFiles("valid/services.yaml", "valid/dependencies.yaml")
                .withPropertyValues("CATALOG_DEFAULT_TIER=4")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void aliasConflictFailsStartup() {
        withFiles("valid/services.yaml", "invalid/dependencies-alias-duplicate-key.yaml")
                .run(ctx -> assertThat(ctx).getFailure()
                        .rootCause().isInstanceOf(CatalogValidationException.class)
                        .hasMessageContaining("tekrarlanan anahtar"));
    }

    @Test
    void aliasCollidingWithCanonicalNameFailsStartup() {
        withFiles("valid/services.yaml", "invalid/dependencies-alias-canonical.yaml")
                .run(ctx -> assertThat(ctx).getFailure()
                        .rootCause().isInstanceOf(CatalogValidationException.class)
                        .hasMessageContaining("kanonik ad"));
    }

    @Test
    void invalidTierFailsStartup() {
        withFiles("invalid/services-tier-four.yaml", "valid/dependencies.yaml")
                .run(ctx -> assertThat(ctx).getFailure()
                        .rootCause().isInstanceOf(CatalogValidationException.class)
                        .hasMessageContaining("tier 1-3 arasında olmalı"));
    }

    private ApplicationContextRunner withFiles(String services, String dependencies) {
        return runner.withPropertyValues(
                "SERVICES_YAML_PATH=" + path(services),
                "DEPENDENCIES_YAML_PATH=" + path(dependencies));
    }

    @Configuration
    @EnableConfigurationProperties(PlatformProperties.class)
    @Import(CatalogConfiguration.class)
    static class Config {
    }
}
