package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * OpenAPI çıktısı ve Swagger arayüzü yalnızca /api/v1 yollarını gösterir; hata biçimi /api/v1 dışındaki
 * uçlara (actuator, springdoc) dokunmaz (E4). Docker gerektirir.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiIT {

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Path CONFIG = Path.of("..", "config").toAbsolutePath().normalize();

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("NEO4J_URI", NEO4J::getBoltUrl);
        registry.add("NEO4J_PASSWORD", NEO4J::getAdminPassword);
        registry.add("INGEST_ENABLED", () -> "false");
        registry.add("SERVICES_YAML_PATH", () -> CONFIG.resolve("services.yaml").toString());
        registry.add("DEPENDENCIES_YAML_PATH", () -> CONFIG.resolve("dependencies.yaml").toString());
    }

    @Autowired
    TestRestTemplate http;

    @Test
    void apiDocsListOnlyApiV1Paths() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/v3/api-docs", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode doc = MAPPER.readTree(response.getBody());
        assertThat(doc.get("openapi").asText()).startsWith("3.");
        List<String> paths = new ArrayList<>();
        doc.get("paths").fieldNames().forEachRemaining(paths::add);
        assertThat(paths).contains("/api/v1/impact", "/api/v1/graph", "/api/v1/services/{name}",
                "/api/v1/ingest/refresh", "/api/v1/config");
        assertThat(paths).allMatch(p -> p.startsWith("/api/v1/"));
        assertThat(doc.has("code")).isFalse();
    }

    @Test
    void swaggerUiIsServed() {
        ResponseEntity<String> response = http.getForEntity("/swagger-ui.html", String.class);
        if (response.getStatusCode().is3xxRedirection()) {
            URI location = response.getHeaders().getLocation();
            response = http.getForEntity(location.toString(), String.class);
        }

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).contains("swagger-ui");
    }

    @Test
    void actuatorHealthKeepsItsOwnFormat() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/actuator/health", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = MAPPER.readTree(response.getBody());
        assertThat(body.get("status").asText()).isEqualTo("UP");
        assertThat(body.has("code")).isFalse();
    }

    @Test
    void unknownPathOutsideApiKeepsSpringErrorFormat() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/nope", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        JsonNode body = MAPPER.readTree(response.getBody());
        assertThat(body.has("code")).isFalse();
        assertThat(body.get("path").asText()).isEqualTo("/nope");
    }

    @Test
    void unknownApiPathUsesContractErrorFormat() throws Exception {
        ResponseEntity<String> response = http.getForEntity("/api/v1/nope", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(MAPPER.readTree(response.getBody()).get("code").asText()).isEqualTo("NOT_FOUND");
    }
}
