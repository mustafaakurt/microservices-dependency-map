package com.depmap.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.depmap.testsupport.CatalogFixtures;

/** Neo4j kapalıyken: uygulama açılır, genel health DOWN, liveness UP, readiness DOWN, log anlamlı. */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class Neo4jUnavailableTest {

    private static final String CLOSED_URI = "bolt://127.0.0.1:" + closedPort();

    @DynamicPropertySource
    static void neo4jProperties(DynamicPropertyRegistry registry) {
        CatalogFixtures.registerValid(registry);
        registry.add("NEO4J_URI", () -> CLOSED_URI);
        registry.add("NEO4J_PASSWORD", () -> "unused");
        registry.add("NEO4J_CONNECTION_TIMEOUT", () -> "2s");
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    Neo4jConnectivityCheck connectivityCheck;

    @Test
    @SuppressWarnings("unchecked")
    void overallHealthIsDownButLivenessIsUp() {
        ResponseEntity<Map> health = http.getForEntity("/actuator/health", Map.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(health.getBody()).containsEntry("status", "DOWN");
        Map<String, Object> components = (Map<String, Object>) health.getBody().get("components");
        assertThat((Map<String, Object>) components.get("neo4j")).containsEntry("status", "DOWN");

        ResponseEntity<Map> liveness = http.getForEntity("/actuator/health/liveness", Map.class);
        assertThat(liveness.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(liveness.getBody()).containsEntry("status", "UP");

        ResponseEntity<Map> readiness = http.getForEntity("/actuator/health/readiness", Map.class);
        assertThat(readiness.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(readiness.getBody()).containsEntry("status", "DOWN");
    }

    @Test
    void apiReturns503InsteadOfRaw500() {
        for (String path : java.util.List.of("/api/v1/impact?service=account", "/api/v1/services",
                "/api/v1/services/account")) {
            ResponseEntity<Map> response = http.getForEntity(path, Map.class);
            assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(response.getBody()).as(path).containsEntry("status", 503)
                    .containsEntry("code", "GRAPH_NOT_READY").containsKeys("message", "hint");
        }
    }

    @Test
    void connectivityCheckLogsMeaningfulError(CapturedOutput output) {
        assertThat(connectivityCheck.check()).isFalse();

        assertThat(output.getOut())
                .contains("Neo4j'ye bağlanılamadı (uri=" + CLOSED_URI + ")")
                .contains("NEO4J_URI")
                .contains("readiness DOWN");
    }

    private static int closedPort() {
        // Boş bir port bulup hemen kapatıyoruz; böylece bağlantı reddedilir, zaman aşımı beklenmez.
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
