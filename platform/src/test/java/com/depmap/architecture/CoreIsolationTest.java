package com.depmap.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Çekirdek (merge, analysis) hiçbir kaynağı bilmez: yalnızca adapter sözleşmesini
 * (com.depmap.adapter kökü) görebilir; somut adapter'lar, Neo4j, Tempo ve dosya okuma yasaktır.
 * Yeni bağımlılık eklememek için kaynak dosyaların import satırları taranır.
 */
class CoreIsolationTest {

    private static final Path MAIN = Path.of("src/main/java/com/depmap");
    private static final List<String> CORE_PACKAGES = List.of("merge", "analysis");

    private static final List<Pattern> FORBIDDEN = List.of(
            // com.depmap.adapter.<altpaket> (somut adapter); kökteki sözleşme tipleri büyük harfle başlar.
            Pattern.compile("^import\\s+(static\\s+)?com\\.depmap\\.adapter\\.[a-z]"),
            Pattern.compile("^import\\s+(static\\s+)?com\\.depmap\\.(graph|api)\\."),
            Pattern.compile("^import\\s+(static\\s+)?org\\.neo4j\\."),
            Pattern.compile("^import\\s+(static\\s+)?org\\.springframework\\.data\\.neo4j\\."),
            Pattern.compile("^import\\s+(static\\s+)?java\\.nio\\.file\\.Files\\b"),
            Pattern.compile("^import\\s+(static\\s+)?java\\.io\\.File"),
            Pattern.compile("(?i)^import\\s+.*tempo"));

    @Test
    void corePackagesDependOnlyOnAdapterContract() throws IOException {
        List<String> violations = new ArrayList<>();
        for (String pkg : CORE_PACKAGES) {
            Path dir = MAIN.resolve(pkg);
            assertThat(dir).as("çekirdek paketi bulunmalı").isDirectory();
            try (Stream<Path> files = Files.walk(dir)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    for (String line : Files.readAllLines(file)) {
                        if (isForbidden(line)) {
                            violations.add(MAIN.relativize(file) + ": " + line.trim());
                        }
                    }
                }
            }
        }
        assertThat(violations).as("çekirdekte yasak import").isEmpty();
    }

    @Test
    void ruleCatchesConcreteAdapterButAllowsContract() {
        assertThat(isForbidden("import com.depmap.adapter.trace.TempoClient;")).isTrue();
        assertThat(isForbidden("import org.neo4j.driver.Driver;")).isTrue();
        assertThat(isForbidden("import com.depmap.graph.GraphRepository;")).isTrue();
        assertThat(isForbidden("import java.nio.file.Files;")).isTrue();
        assertThat(isForbidden("import com.depmap.adapter.RawRelation;")).isFalse();
        assertThat(isForbidden("import java.util.List;")).isFalse();
    }

    private static boolean isForbidden(String line) {
        String trimmed = line.trim();
        return FORBIDDEN.stream().anyMatch(p -> p.matcher(trimmed).find());
    }
}
