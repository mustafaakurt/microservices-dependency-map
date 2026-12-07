package com.depmap.adapter.catalog;

import static com.depmap.testsupport.CatalogFixtures.path;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/** services.yaml okuma ve Analiz Kuralları bölüm 7 doğrulamaları. */
class CatalogAdapterTest {

    // Maven modül dizininden (platform/) çalışır; gerçek dosya repo kökündeki config/ altındadır.
    private static final Path REAL_SERVICES = Path.of("../config/services.yaml");

    @Test
    void readsRealServicesYaml() {
        List<ServiceInfo> services = new CatalogAdapter(REAL_SERVICES).services();

        assertThat(services).extracting(ServiceInfo::name).containsExactly(
                "channel-api", "customer", "account", "transfer", "fraud", "ledger", "notification",
                "core-banking");
        assertThat(services).filteredOn(ServiceInfo::external).extracting(ServiceInfo::name)
                .containsExactly("core-banking");
        assertThat(services).filteredOn(s -> s.name().equals("core-banking")).singleElement()
                .isEqualTo(new ServiceInfo("core-banking", "Hesap Ekibi", "Hesaplar", "#hesap-ekibi", 1, true));
        assertThat(services).filteredOn(s -> s.name().equals("notification")).singleElement()
                .extracting(ServiceInfo::tier).isEqualTo(3);
    }

    @Test
    void readsValidFixtureWithOptionalFields() {
        assertThat(new CatalogAdapter(path("valid/services.yaml")).services()).containsExactly(
                new ServiceInfo("alpha", "Ekip A", "Alan A", "#ekip-a", 1, false),
                new ServiceInfo("beta", "Ekip B", "Alan B", "#ekip-b", 3, true));
    }

    @Test
    void tierZeroIsRejected() {
        assertInvalid("invalid/services-tier-zero.yaml", "tier 1-3 arasında olmalı", "0");
    }

    @Test
    void tierFourIsRejected() {
        assertInvalid("invalid/services-tier-four.yaml", "tier 1-3 arasında olmalı", "4");
    }

    @Test
    void nonNumericTierIsRejected() {
        assertInvalid("invalid/services-tier-text.yaml", "tier 1-3 arasında olmalı", "bir");
    }

    @Test
    void missingTierIsRejected() {
        assertInvalid("invalid/services-tier-missing.yaml", "tier zorunlu");
    }

    @Test
    void missingNameIsRejected() {
        assertInvalid("invalid/services-name-missing.yaml", "services[0]", "name zorunlu");
    }

    @Test
    void duplicateServiceNameIsRejected() {
        assertInvalid("invalid/services-duplicate-name.yaml", "services[1]", "'alpha' birden fazla kez tanımlı");
    }

    @Test
    void nonBooleanExternalIsRejected() {
        assertInvalid("invalid/services-external-not-boolean.yaml", "external true veya false olmalı");
    }

    @Test
    void duplicateKeyIsRejectedByParser() throws Exception {
        Path file = path("invalid/services-duplicate-key.yaml");
        // Fixture'ın gerçekten tekrarlanan anahtar içerdiğinin kanıtı: varsayılan SnakeYAML onu sessizce kabul eder.
        assertThat(new Yaml().<Object>load(Files.readString(file))).isNotNull();

        assertInvalid("invalid/services-duplicate-key.yaml", "tekrarlanan anahtar", "tier");
    }

    @Test
    void malformedYamlIsRejected() {
        assertInvalid("invalid/services-malformed.yaml", "YAML ayrıştırılamadı");
    }

    @Test
    void missingServicesListIsRejected() {
        assertInvalid("invalid/services-no-list.yaml", "services listesi zorunlu");
    }

    @Test
    void missingFileIsRejected() {
        Path missing = path("valid/services.yaml").resolveSibling("yok.yaml");
        assertThatThrownBy(() -> new CatalogAdapter(missing))
                .isInstanceOf(CatalogValidationException.class)
                .hasMessageContaining("dosya okunamadı");
    }

    @Test
    void allErrorsAreReportedTogether() {
        assertThatThrownBy(() -> new CatalogAdapter(path("invalid/services-two-errors.yaml")))
                .isInstanceOfSatisfying(CatalogValidationException.class, e -> assertThat(e.errors())
                        .hasSize(2)
                        .anySatisfy(m -> assertThat(m).contains("alpha").contains("0"))
                        .anySatisfy(m -> assertThat(m).contains("beta").contains("9")));
    }

    private static void assertInvalid(String fixture, String... expectedFragments) {
        Path file = path(fixture);
        assertThatThrownBy(() -> new CatalogAdapter(file))
                .isInstanceOfSatisfying(CatalogValidationException.class, e -> {
                    assertThat(e.file()).isEqualTo(file);
                    assertThat(e.getMessage()).contains(expectedFragments);
                });
    }
}
