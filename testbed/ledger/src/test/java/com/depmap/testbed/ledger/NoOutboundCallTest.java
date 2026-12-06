package com.depmap.testbed.ledger;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Ground truth #14 (S5): ledger -> core-banking ilişkisi yalnızca MANUAL kaynaktan gelmelidir. Kodda HTTP
 * istemcisi veya dış sistem adresi olursa STATIC tarayıcı (ve çağrı yapılırsa TRACE) bu kenarı bulur ve
 * senaryo bozulur. Test, ledger'ın kaynaklarını ve POM'unu bu izlere karşı tarar.
 */
class NoOutboundCallTest {

    // Surefire modül klasöründe çalışır.
    private static final Path MAIN = Path.of("src", "main");
    private static final Path POM = Path.of("pom.xml");

    private static final List<String> FORBIDDEN_IN_SOURCES = List.of(
            "core-banking", "corebanking", "core_banking",
            "feignclient", "restclient", "resttemplate", "webclient", "httpclient", "http://", "https://");

    private static final List<String> FORBIDDEN_IN_POM = List.of(
            "openfeign", "spring-boot-starter-webflux", "httpclient");

    @Test
    void mainSourcesContainNoOutboundCallOrCoreBankingReference() throws IOException {
        assertThat(MAIN).isDirectory();
        try (Stream<Path> files = Files.walk(MAIN)) {
            List<Path> sources = files.filter(Files::isRegularFile).toList();
            assertThat(sources).isNotEmpty();
            for (Path file : sources) {
                String content = Files.readString(file, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                for (String token : FORBIDDEN_IN_SOURCES) {
                    assertThat(content).as("%s içinde '%s'", file, token).doesNotContain(token);
                }
            }
        }
    }

    @Test
    void pomHasNoHttpClientDependency() throws IOException {
        String pom = Files.readString(POM, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
        for (String token : FORBIDDEN_IN_POM) {
            assertThat(pom).as("pom.xml içinde '%s'", token).doesNotContain(token);
        }
    }
}
