package com.depmap.adapter.staticscan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.Source;
import com.depmap.testsupport.TestbedServices;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Ayardaki kökleri dolaşan adapter: servis kökü veya servis klasörlerini içeren üst klasör. */
class StaticAdapterTest {

    private static final Instant NOW = Instant.parse("2026-12-13T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    Path tmp;

    private static StaticAdapter adapter(List<Path> roots) {
        return new StaticAdapter(roots, new ServiceScanner(ServiceScanner.defaultDetectors()), CLOCK);
    }

    @Test
    void sourceIsStatic() {
        assertThat(adapter(TestbedServices.roots()).source()).isEqualTo(Source.STATIC);
    }

    @Test
    void scanningEachServiceFolderSeparatelyEqualsScanningTheirParentOnce() throws IOException {
        List<Path> children;
        try (Stream<Path> list = Files.list(TestbedServices.DIR)) {
            children = list.filter(Files::isDirectory).sorted().toList();
        }
        Set<RawRelation> separately = new HashSet<>();
        for (Path child : children) {
            separately.addAll(adapter(List.of(child)).collect());
        }

        List<RawRelation> parent = adapter(List.of(TestbedServices.DIR)).collect();

        assertThat(parent).isNotEmpty().doesNotHaveDuplicates();
        assertThat(new HashSet<>(parent)).isEqualTo(separately);
    }

    @Test
    void configuredTestbedRootsCoverEveryCatalogServiceAndNothingElse() {
        Set<String> from = new HashSet<>();
        adapter(TestbedServices.roots()).collect().forEach(r -> from.add(r.from().name()));

        assertThat(from).containsExactlyInAnyOrderElementsOf(TestbedServices.names());
    }

    @Test
    void parentFolderWarnsForChildWithSourcesButNoApplicationName() throws IOException {
        Path parent = tmp.resolve("repos");
        ServiceScannerTest.write(parent.resolve("orders/src/main/resources/application.yml"),
                "spring:\n  application:\n    name: orders\n");
        ServiceScannerTest.write(parent.resolve("shared-lib/src/main/java/x/Util.java"), "package x; class Util {}");
        Files.createDirectories(parent.resolve("docs"));
        StaticAdapter adapter = adapter(List.of(parent));

        adapter.collect();

        assertThat(adapter.warnings()).singleElement().asString().contains("shared-lib")
                .contains("spring.application.name");
    }

    @Test
    void rootWithoutAnyServiceWarns() throws IOException {
        Path empty = Files.createDirectories(tmp.resolve("empty"));
        StaticAdapter adapter = adapter(List.of(empty));

        assertThat(adapter.collect()).isEmpty();
        assertThat(adapter.warnings()).singleElement().asString().contains(empty.toString());
    }

    @Test
    void missingRootFailsTheSource() {
        Path missing = tmp.resolve("does-not-exist");

        assertThatThrownBy(() -> adapter(List.of(missing)).collect())
                .isInstanceOf(StaticScanException.class).hasMessageContaining(missing.toString());
    }

    @Test
    void emptyRootsDisableTheSourceWithWarning() {
        StaticAdapter adapter = adapter(List.of());

        assertThat(adapter.enabled()).isFalse();
        assertThat(adapter.warnings()).singleElement().asString().contains(StaticAdapter.NOT_CONFIGURED);
    }

    @Test
    void configuredRootsEnableTheSource() {
        assertThat(adapter(TestbedServices.roots()).enabled()).isTrue();
    }

    @Test
    void warningsDoNotCarryOverToTheNextCollect() throws IOException {
        Path root = tmp.resolve("orders");
        ServiceScannerTest.write(root.resolve("src/main/resources/application.yml"),
                "spring:\n  application:\n    name: orders\n");
        Path broken = root.resolve("src/main/java/x/Broken.java");
        ServiceScannerTest.write(broken, "package x; class Broken { void m( }");
        StaticAdapter adapter = adapter(List.of(root));

        adapter.collect();
        assertThat(adapter.warnings()).singleElement().asString().contains("Broken.java");

        Files.writeString(broken, "package x; class Broken { void m() {} }");
        adapter.collect();
        assertThat(adapter.warnings()).isEmpty();
    }
}
