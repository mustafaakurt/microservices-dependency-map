package com.depmap.adapter.manual;

import static com.depmap.testsupport.CatalogFixtures.path;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.CatalogValidationException;
import com.depmap.adapter.catalog.ServiceInfo;

/** dependencies.yaml okuma, alias kuralları ve bilinmeyen servis uyarıları. */
class ManualAdapterTest {

    // Maven modül dizininden (platform/) çalışır; gerçek dosyalar repo kökündeki config/ altındadır.
    private static final Path REAL_SERVICES = Path.of("../config/services.yaml");
    private static final Path REAL_DEPENDENCIES = Path.of("../config/dependencies.yaml");

    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static final List<ServiceInfo> FIXTURE_SERVICES = List.of(
            new ServiceInfo("alpha", "Ekip A", "Alan A", "#ekip-a", 1, false),
            new ServiceInfo("beta", "Ekip B", "Alan B", "#ekip-b", 3, true));

    @Test
    void readsRealDependenciesYaml() {
        List<ServiceInfo> services = new CatalogAdapter(REAL_SERVICES).services();
        ManualAdapter adapter = new ManualAdapter(REAL_DEPENDENCIES, services, CLOCK);

        assertThat(adapter.source()).isEqualTo(Source.MANUAL);
        assertThat(adapter.collect()).containsExactly(new RawRelation(
                RelationType.CALLS, NodeRef.service("ledger"), NodeRef.service("core-banking"), Source.MANUAL, NOW));
        assertThat(adapter.aliases().asMap()).containsExactly(Map.entry("account-service", "account"));
        assertThat(adapter.warnings()).isEmpty();
    }

    @Test
    void emitsRawNamesAndNodeKindsByType() {
        ManualAdapter adapter = load("valid/dependencies.yaml");

        // Ad ham kalır: alias çözümü birleştirme motorunun işidir (Mimari bölüm 4-5).
        assertThat(adapter.collect()).containsExactly(
                new RawRelation(RelationType.CALLS, NodeRef.service("alpha-service"), NodeRef.service("beta"),
                        Source.MANUAL, NOW),
                new RawRelation(RelationType.PUBLISHES, NodeRef.service("beta"), NodeRef.topic("kafka:test.events"),
                        Source.MANUAL, NOW));
        assertThat(adapter.aliases().resolve("alpha-service")).isEqualTo("alpha");
        assertThat(adapter.warnings()).isEmpty();
    }

    @Test
    void unknownServiceInDependencyWarnsButRecordIsStillProduced() {
        ManualAdapter adapter = load("warn/dependencies-unknown-service.yaml");

        assertThat(adapter.collect()).containsExactly(new RawRelation(
                RelationType.CALLS, NodeRef.service("alpha"), NodeRef.service("gamma"), Source.MANUAL, NOW));
        assertThat(adapter.warnings()).singleElement().asString()
                .contains("dependencies[0]").contains("'gamma' services.yaml'da yok");
    }

    @Test
    void aliasTargetMissingFromCatalogWarns() {
        ManualAdapter adapter = load("warn/dependencies-alias-unknown-target.yaml");

        assertThat(adapter.aliases().resolve("gamma-service")).isEqualTo("gamma");
        assertThat(adapter.warnings()).singleElement().asString()
                .contains("aliases.gamma-service").contains("'gamma' services.yaml'da yok");
    }

    @Test
    void aliasMappedToItselfIsAccepted() {
        ManualAdapter adapter = load("warn/dependencies-alias-self.yaml");

        assertThat(adapter.aliases().resolve("alpha")).isEqualTo("alpha");
        assertThat(adapter.warnings()).isEmpty();
    }

    @Test
    void sameAliasMappedTwiceIsRejectedByParser() throws Exception {
        Path file = path("invalid/dependencies-alias-duplicate-key.yaml");
        // Fixture'ın gerçekten tekrarlanan anahtar içerdiğinin kanıtı: varsayılan SnakeYAML onu sessizce
        // kabul eder ve son değeri tutar. allowDuplicateKeys=false olmasaydı çatışma görünmezdi.
        Map<String, Map<String, String>> lenient = new Yaml().load(Files.readString(file));
        assertThat(lenient.get("aliases")).containsExactly(Map.entry("alpha-service", "beta"));

        assertInvalid("invalid/dependencies-alias-duplicate-key.yaml", "tekrarlanan anahtar", "alpha-service");
    }

    @Test
    void aliasCollidingWithAnotherCanonicalNameIsRejected() {
        assertInvalid("invalid/dependencies-alias-canonical.yaml", "aliases.alpha", "kanonik ad");
    }

    @Test
    void aliasPointingToAnotherAliasIsRejected() {
        assertInvalid("invalid/dependencies-alias-chain.yaml", "aliases.alpha-api", "zincir");
    }

    @Test
    void invalidTypeIsRejected() {
        assertInvalid("invalid/dependencies-bad-type.yaml", "dependencies[0]", "geçersiz type 'USES'");
    }

    @Test
    void missingFromIsRejected() {
        assertInvalid("invalid/dependencies-missing-from.yaml", "dependencies[0]", "from zorunlu");
    }

    @Test
    void missingToIsRejected() {
        assertInvalid("invalid/dependencies-missing-to.yaml", "dependencies[0]", "to zorunlu");
    }

    @Test
    void missingFileIsRejected() {
        Path missing = path("valid/dependencies.yaml").resolveSibling("yok.yaml");
        assertThatThrownBy(() -> new ManualAdapter(missing, FIXTURE_SERVICES, CLOCK))
                .isInstanceOf(CatalogValidationException.class)
                .hasMessageContaining("dosya okunamadı");
    }

    private static ManualAdapter load(String fixture) {
        return new ManualAdapter(path(fixture), FIXTURE_SERVICES, CLOCK);
    }

    private static void assertInvalid(String fixture, String... expectedFragments) {
        Path file = path(fixture);
        assertThatThrownBy(() -> new ManualAdapter(file, FIXTURE_SERVICES, CLOCK))
                .isInstanceOfSatisfying(CatalogValidationException.class, e -> {
                    assertThat(e.file()).isEqualTo(file);
                    assertThat(e.getMessage()).contains(expectedFragments);
                });
    }
}
