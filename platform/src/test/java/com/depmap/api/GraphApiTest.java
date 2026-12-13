package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.merge.DerivedDependency;
import com.depmap.testsupport.GroundTruthGraph;
import com.depmap.testsupport.GroundTruthReader;
import com.depmap.testsupport.JsonShape;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** GET /api/v1/graph: sözleşme, kenar yönü, filtreler ve hata kodları (E2). */
@WebMvcTest(controllers = {GraphController.class, ServiceController.class})
@Import(ApiTestConfig.class)
class GraphApiTest {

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
    void responseFieldsMatchContractExample() throws Exception {
        JsonShape.assertSameShape(body(get("/api/v1/graph")).toString(), "graph.json");
    }

    @Test
    void defaultViewHasAllServicesAndDependsOnEdges() throws Exception {
        JsonNode body = body(get("/api/v1/graph"));

        assertThat(body.get("nodes")).hasSize(8);
        assertThat(body.get("nodes")).allSatisfy(n -> assertThat(n.get("type").asText()).isEqualTo("SERVICE"));
        assertThat(body.get("edges")).hasSize(12);
        assertThat(body.get("generatedAt").asText()).isEqualTo("2026-12-13T10:00:00Z");
    }

    @Test
    void edgeDirectionIsDependentToDependency() throws Exception {
        // A, B'yi çağırıyorsa A → B; Kafka'da tüketici → üretici (ledger → transfer).
        Set<String> expected = new HashSet<>();
        for (DerivedDependency d : GroundTruthGraph.full()) {
            expected.add(d.from() + "->" + d.to());
        }

        Set<String> actual = new HashSet<>();
        for (JsonNode e : body(get("/api/v1/graph")).get("edges")) {
            assertThat(e.get("id").asText()).isEqualTo(e.get("source").asText() + "->" + e.get("target").asText());
            actual.add(e.get("id").asText());
        }

        assertThat(actual).isEqualTo(expected).contains("channel-api->account", "ledger->transfer")
                .doesNotContain("account->channel-api", "transfer->ledger");
    }

    @Test
    void callsEdgeTakesMetricsFromUnderlyingCallsEdge() throws Exception {
        JsonNode edge = edge(body(get("/api/v1/graph")), "channel-api->account");

        assertThat(edge.get("type").asText()).isEqualTo("CALLS");
        assertThat(edge.get("callCount").asLong()).isEqualTo(100);
        assertThat(edge.get("errorRate").asDouble()).isEqualTo(0.01);
        assertThat(edge.get("p95Ms").asDouble()).isEqualTo(50.0);
        assertThat(edge.get("lastSeen").asText()).isEqualTo("2026-12-13T09:55:00Z");
        assertThat(edge.get("via").isNull()).isTrue();
        assertThat(edge.get("class").asText()).isEqualTo("KESIN");
    }

    @Test
    void consumesEdgeHasViaAndNullMetrics() throws Exception {
        JsonNode edge = edge(body(get("/api/v1/graph")), "ledger->transfer");

        assertThat(edge.get("type").asText()).isEqualTo("CONSUMES");
        assertThat(edge.get("via")).extracting(JsonNode::asText).containsExactly("kafka:transfer.completed");
        for (String field : List.of("callCount", "errorRate", "p95Ms", "lastSeen")) {
            assertThat(edge.get(field).isNull()).as(field).isTrue();
        }
    }

    @Test
    void edgeWithoutTraceHasNullMetrics() throws Exception {
        // #9: yalnızca STATIC, güven 3, POTANSIYEL.
        JsonNode edge = edge(body(get("/api/v1/graph")), "transfer->notification");

        assertThat(edge.get("sources")).extracting(JsonNode::asText).containsExactly("STATIC");
        assertThat(edge.get("confidence").asInt()).isEqualTo(3);
        assertThat(edge.get("class").asText()).isEqualTo("POTANSIYEL");
        for (String field : List.of("callCount", "errorRate", "p95Ms", "lastSeen")) {
            assertThat(edge.get(field).isNull()).as(field).isTrue();
        }
    }

    @Test
    void edgeWithoutCallsEdgeDataHasNullMetrics() throws Exception {
        // Sahte okuyucuda customer → account için CALLS metriği yok.
        JsonNode edge = edge(body(get("/api/v1/graph")), "customer->account");

        assertThat(edge.get("callCount").isNull()).isTrue();
        assertThat(edge.get("lastSeen").isNull()).isTrue();
    }

    @Test
    void minConfidenceHidesWeakerEdgesButKeepsNodes() throws Exception {
        JsonNode body = body(get("/api/v1/graph").param("minConfidence", "7"));

        assertThat(body.get("nodes")).hasSize(8);
        assertThat(ids(body.get("edges"))).hasSize(11).doesNotContain("transfer->notification");
        assertThat(body.get("edges")).allSatisfy(e -> assertThat(e.get("confidence").asInt()).isGreaterThanOrEqualTo(7));
    }

    @Test
    void includeExternalFalseDropsExternalServicesAndTheirEdges() throws Exception {
        JsonNode body = body(get("/api/v1/graph").param("includeExternal", "false"));

        assertThat(body.get("nodes")).extracting(n -> n.get("id").asText()).hasSize(7).doesNotContain("core-banking");
        assertThat(ids(body.get("edges"))).hasSize(11).doesNotContain("ledger->core-banking");
    }

    @Test
    void nodesCarryCatalogRiskCycleAndSpof() throws Exception {
        JsonNode body = body(get("/api/v1/graph"));
        JsonNode services = MAPPER.readTree(mvc.perform(get("/api/v1/services")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        for (JsonNode s : services) {
            JsonNode node = node(body, s.get("name").asText());
            assertThat(node.get("label").asText()).isEqualTo(s.get("name").asText());
            assertThat(node.get("team")).isEqualTo(s.get("team"));
            assertThat(node.get("tier")).isEqualTo(s.get("tier"));
            assertThat(node.get("external")).isEqualTo(s.get("external"));
            assertThat(node.get("riskScore")).isEqualTo(s.get("riskScore"));
            assertThat(node.get("riskLevel")).isEqualTo(s.get("riskLevel"));
        }
        List<String> inCycle = new ArrayList<>();
        List<String> spof = new ArrayList<>();
        body.get("nodes").forEach(n -> {
            if (n.get("inCycle").asBoolean()) {
                inCycle.add(n.get("id").asText());
            }
            if (n.get("spofCandidate").asBoolean()) {
                spof.add(n.get("id").asText());
            }
        });
        assertThat(inCycle).containsExactlyInAnyOrder("account", "customer", "transfer", "notification", "ledger");
        assertThat(spof).containsExactlyInAnyOrder("account", "customer");
        assertThat(node(body, "core-banking").get("external").asBoolean()).isTrue();
    }

    @Test
    void fullViewIsNotSupportedInMvp() throws Exception {
        mvc.perform(get("/api/v1/graph").param("view", "full"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.hint").value("view=full MVP'de desteklenmiyor; view=dependencies kullanın"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"view=services", "minConfidence=0", "minConfidence=11", "minConfidence=abc",
            "includeExternal=evet"})
    void invalidParameterIs400(String query) throws Exception {
        String[] kv = query.split("=");
        mvc.perform(get("/api/v1/graph").param(kv[0], kv[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.hint").isNotEmpty());
    }

    @Test
    void emptyGraphIs503() throws Exception {
        when(reader.services()).thenReturn(List.of());

        mvc.perform(get("/api/v1/graph"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    private JsonNode body(MockHttpServletRequestBuilder request) throws Exception {
        return MAPPER.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static List<String> ids(JsonNode edges) {
        List<String> ids = new ArrayList<>();
        edges.forEach(e -> ids.add(e.get("id").asText()));
        return ids;
    }

    private static JsonNode edge(JsonNode body, String id) {
        return ImpactApiTest.find(body.get("edges"), "id", id);
    }

    private static JsonNode node(JsonNode body, String id) {
        return ImpactApiTest.find(body.get("nodes"), "id", id);
    }
}
