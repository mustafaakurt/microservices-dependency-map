package com.depmap.api;

import static com.depmap.api.ImpactApiTest.find;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.graph.GraphUnavailableException;
import com.depmap.testsupport.GroundTruthReader;
import com.depmap.testsupport.JsonShape;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/v1/services ve /api/v1/services/{name}: sözleşme ve içerik (E1). */
@WebMvcTest(controllers = {ImpactController.class, ServiceController.class})
@Import(ApiTestConfig.class)
class ServiceApiTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GraphReader reader;

    @BeforeEach
    void groundTruthGraph() {
        GroundTruthReader.stub(reader);
    }

    @Test
    void listFieldsMatchContractExample() throws Exception {
        JsonShape.assertSameShape(body("/api/v1/services"), "services.json");
    }

    @Test
    void listHasEveryGraphServiceWithTierAndExternalFromGraph() throws Exception {
        JsonNode list = MAPPER.readTree(body("/api/v1/services"));

        assertThat(list).extracting(s -> s.get("name").asText()).containsExactlyInAnyOrderElementsOf(
                GroundTruthReader.services().stream().map(s -> s.name()).toList());
        JsonNode core = find(list, "name", "core-banking");
        assertThat(core.get("external").asBoolean()).isTrue();
        assertThat(core.get("tier").asInt()).isEqualTo(1);
        assertThat(find(list, "name", "notification").get("tier").asInt()).isEqualTo(3);
        assertThat(find(list, "name", "account").get("riskLevel").asText()).isIn("YUKSEK", "ORTA", "DUSUK");
    }

    @Test
    void detailFieldsMatchContractExample() throws Exception {
        JsonShape.assertSameShape(body("/api/v1/services/account"), "service-detail.json");
    }

    @Test
    void detailListsDependenciesWithConfidenceAndClass() throws Exception {
        JsonNode account = MAPPER.readTree(body("/api/v1/services/account"));

        assertThat(account.get("contact").asText()).isEqualTo("#hesap-ekibi");
        // ground-truth.yaml: account → customer; channel-api, customer, transfer → account.
        assertThat(account.get("dependsOn")).extracting(d -> d.get("service").asText()).containsExactly("customer");
        assertThat(account.get("dependents")).extracting(d -> d.get("service").asText())
                .containsExactly("channel-api", "customer", "transfer");
        JsonNode dependsOn = account.get("dependsOn").get(0);
        assertThat(dependsOn.get("class").asText()).isEqualTo("KESIN");
        assertThat(dependsOn.get("confidence").asInt()).isBetween(7, 10);
        assertThat(dependsOn.has("edgeClass")).isFalse();
    }

    @Test
    void detailMetricsAggregateIncomingCalls() throws Exception {
        JsonNode metrics = MAPPER.readTree(body("/api/v1/services/account")).get("metrics");

        assertThat(metrics.get("callCount").asLong()).isEqualTo(400L);
        assertThat(metrics.get("errorRate").asDouble()).isCloseTo(0.04, within(1e-9));
        assertThat(metrics.get("p95Ms").asDouble()).isEqualTo(50.0);
    }

    @Test
    void detailMetricsAreNullWithoutTrace() throws Exception {
        JsonNode metrics = MAPPER.readTree(body("/api/v1/services/fraud")).get("metrics");

        assertThat(metrics.get("callCount").isNull()).isTrue();
        assertThat(metrics.get("errorRate").isNull()).isTrue();
        assertThat(metrics.get("p95Ms").isNull()).isTrue();
    }

    @Test
    void detailHasEndpointsAndTopics() throws Exception {
        JsonNode account = MAPPER.readTree(body("/api/v1/services/account"));
        JsonNode transfer = MAPPER.readTree(body("/api/v1/services/transfer"));

        assertThat(account.at("/endpoints/1/method").asText()).isEqualTo("GET");
        assertThat(account.at("/endpoints/1/path").asText()).isEqualTo("/accounts/{id}/balance");
        assertThat(account.at("/endpoints/1/callers")).extracting(JsonNode::asText)
                .containsExactly("channel-api", "transfer");
        assertThat(transfer.at("/topics/publishes")).extracting(JsonNode::asText)
                .containsExactly("kafka:transfer.completed");
        assertThat(transfer.at("/topics/consumes")).isEmpty();
    }

    @Test
    void unknownServiceIs404() throws Exception {
        mvc.perform(get("/api/v1/services/acount"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"))
                .andExpect(jsonPath("$.hint").value("Benzer servis: account"));
    }

    @Test
    void emptyGraphIs503() throws Exception {
        when(reader.services()).thenReturn(List.of());

        mvc.perform(get("/api/v1/services")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
        mvc.perform(get("/api/v1/services/account")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    @Test
    void unreachableNeo4jIs503() throws Exception {
        when(reader.services()).thenThrow(new GraphUnavailableException("Neo4j'ye ulaşılamıyor",
                new RuntimeException("connection refused")));

        mvc.perform(get("/api/v1/services")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    private String body(String path) throws Exception {
        return mvc.perform(get(path)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }
}
