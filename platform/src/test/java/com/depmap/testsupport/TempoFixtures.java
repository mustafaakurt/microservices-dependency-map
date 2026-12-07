package com.depmap.testsupport;

import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;

/**
 * {@code src/test/resources/tempo/<set>/} altındaki gerçek Tempo kayıtları (bkz. README.md):
 * {@code search.json} ve {@code traces/<traceId>.json}.
 */
public final class TempoFixtures {

    public static final String BASE_URL = "http://tempo.test";

    private TempoFixtures() {
    }

    public static Path dir(String set) {
        URL url = TempoFixtures.class.getResource("/tempo/" + set);
        if (url == null) {
            throw new IllegalArgumentException("fixture bulunamadı: tempo/" + set);
        }
        try {
            return Path.of(url.toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    public static List<Path> traceFiles(String set) {
        try (Stream<Path> files = Files.list(dir(set).resolve("traces"))) {
            return files.filter(f -> f.toString().endsWith(".json")).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Sahte Tempo: arama ucu search.json'u, trace ucu ilgili dosyayı döner. */
    public static void serve(MockRestServiceServer server, String set) {
        server.expect(manyTimes(), requestTo(org.hamcrest.Matchers.startsWith(BASE_URL + "/api/search?")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(read(dir(set).resolve("search.json")), MediaType.APPLICATION_JSON));
        for (Path file : traceFiles(set)) {
            String id = file.getFileName().toString().replace(".json", "");
            server.expect(manyTimes(), requestTo(BASE_URL + "/api/v2/traces/" + id))
                    .andExpect(method(HttpMethod.GET))
                    .andRespond(withSuccess(read(file), MediaType.APPLICATION_JSON));
        }
    }
}
