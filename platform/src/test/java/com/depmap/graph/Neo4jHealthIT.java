package com.depmap.graph;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.depmap.testsupport.CatalogFixtures;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Neo4j açıkken: genel health, liveness ve readiness UP. Docker gerektirir; Docker yoksa kırmızıdır. */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class Neo4jHealthIT {

    // docker-compose.yml ile aynı imaj.
    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    @DynamicPropertySource
    static void neo4jProperties(DynamicPropertyRegistry registry) {
        CatalogFixtures.registerValid(registry);
        registry.add("NEO4J_URI", NEO4J::getBoltUrl);
        registry.add("NEO4J_USERNAME", () -> "neo4j");
        registry.add("NEO4J_PASSWORD", NEO4J::getAdminPassword);
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    Neo4jConnectivityCheck connectivityCheck;

    @Test
    @SuppressWarnings("unchecked")
    void healthIsUpWithNeo4jComponent() {
        ResponseEntity<Map> response = http.getForEntity("/actuator/health", Map.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).containsEntry("status", "UP");
        Map<String, Object> components = (Map<String, Object>) response.getBody().get("components");
        assertThat((Map<String, Object>) components.get("neo4j")).containsEntry("status", "UP");
    }

    @Test
    void livenessAndReadinessAreUp() {
        assertThat(http.getForEntity("/actuator/health/liveness", Map.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(http.getForEntity("/actuator/health/readiness", Map.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
    }

    @Test
    void connectivityCheckSucceeds() {
        assertThat(connectivityCheck.check()).isTrue();
    }
}
