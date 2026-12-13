package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.graph.ServiceNode;
import com.depmap.testsupport.GroundTruthReader;
import com.depmap.testsupport.JsonShape;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/v1/criticality: sözleşme, sıralama, kenarsız servis ve yuvarlama (E2). */
@WebMvcTest(controllers = {CriticalityController.class, ImpactController.class, ServiceController.class})
@Import(ApiTestConfig.class)
class CriticalityApiTest {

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
        JsonShape.assertSameShape(json("/api/v1/criticality").toString(), "criticality.json");
    }

    @Test
    void sortedByRiskScoreDescendingThenByServiceName() throws Exception {
        JsonNode rows = json("/api/v1/criticality");

        assertThat(rows).hasSize(8);
        List<JsonNode> actual = new ArrayList<>();
        rows.forEach(actual::add);
        List<JsonNode> sorted = new ArrayList<>(actual);
        sorted.sort(Comparator.<JsonNode>comparingDouble(r -> -r.get("riskScore").asDouble())
                .thenComparing(r -> r.get("service").asText()));
        assertThat(actual).isEqualTo(sorted);
        for (int i = 0; i < actual.size(); i++) {
            assertThat(actual.get(i).get("rank").asInt()).isEqualTo(i + 1);
        }
    }

    @Test
    void impactCountsMatchGroundTruth() throws Exception {
        JsonNode rows = json("/api/v1/criticality");

        // Analiz Kuralları bölüm 8 ve ground-truth.yaml.
        assertCounts(rows, "account", 6, 0);
        assertCounts(rows, "customer", 6, 0);
        assertCounts(rows, "transfer", 3, 0);
        assertCounts(rows, "ledger", 1, 2);
        assertCounts(rows, "notification", 0, 3);
        JsonNode account = ImpactApiTest.find(rows, "account");
        assertThat(account.get("spofCandidate").asBoolean()).isTrue();
        assertThat(account.get("inCycle").asBoolean()).isTrue();
        assertThat(account.get("team").asText()).isEqualTo("Hesap Ekibi");
        assertThat(account.get("tier").asInt()).isEqualTo(1);
        assertThat(account.get("callVolume").asLong()).isEqualTo(400);
    }

    @Test
    void externalFlagComesFromCatalog() throws Exception {
        JsonNode rows = json("/api/v1/criticality");

        assertThat(ImpactApiTest.find(rows, "core-banking").get("external").asBoolean()).isTrue();
        assertThat(ImpactApiTest.find(rows, "account").get("external").asBoolean()).isFalse();
    }

    @Test
    void riskScoreIsSameAsServicesAndImpact() throws Exception {
        JsonNode rows = json("/api/v1/criticality");
        JsonNode services = json("/api/v1/services");

        for (JsonNode s : services) {
            JsonNode row = ImpactApiTest.find(rows, s.get("name").asText());
            assertThat(row.get("riskScore")).isEqualTo(s.get("riskScore"));
            assertThat(row.get("riskLevel")).isEqualTo(s.get("riskLevel"));
        }
        JsonNode impact = MAPPER.readTree(mvc.perform(get("/api/v1/impact")
                        .param("service", "account"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(impact.at("/summary/riskScore")).isEqualTo(ImpactApiTest.find(rows, "account").get("riskScore"));
    }

    @Test
    void scoresHaveOneDecimalAndRawValuesThree() throws Exception {
        // Analiz Kuralları bölüm 5: skor ve puanlar 1, ham değerler (betweenness dahil) 3 ondalık.
        for (JsonNode row : json("/api/v1/criticality")) {
            assertDecimals(row.get("riskScore").asDouble(), 1);
            assertDecimals(row.get("betweenness").asDouble(), 3);
        }
        JsonNode impact = MAPPER.readTree(mvc.perform(get("/api/v1/impact")
                        .param("service", "customer"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        for (JsonNode f : impact.get("riskBreakdown")) {
            assertDecimals(f.get("raw").asDouble(), 3);
            assertDecimals(f.get("points").asDouble(), 1);
        }
        // customer için E = 6 / 7 = 0,857142...; 2 ondalıkta 0,86 olurdu.
        assertThat(ImpactApiTest.find(impact.get("riskBreakdown"), "factor", "E").get("raw").asDouble())
                .isEqualTo(0.857);
    }

    @Test
    void serviceWithoutEdgesIsListedWithTierOnlyScore() throws Exception {
        List<ServiceNode> services = new ArrayList<>(GroundTruthReader.services());
        services.add(new ServiceNode("isolated", "Yalnız Ekip", "Yalnız", "#yalniz", 1, false));
        GroundTruthReader.stub(reader, services);

        JsonNode rows = json("/api/v1/criticality");

        assertThat(rows).hasSize(9);
        JsonNode isolated = ImpactApiTest.find(rows, "isolated");
        // Yalnızca T: tier 1 = 1,0 × 25.
        assertThat(isolated.get("riskScore").asDouble()).isEqualTo(25.0);
        assertThat(isolated.get("riskLevel").asText()).isEqualTo("DUSUK");
        assertThat(isolated.get("certainImpact").asInt()).isZero();
        assertThat(isolated.get("fanIn").asInt()).isZero();
        assertThat(isolated.get("betweenness").asDouble()).isZero();
        assertThat(isolated.get("callVolume").asLong()).isZero();
        assertThat(ImpactApiTest.find(json("/api/v1/services"), "name", "isolated").get("riskScore").asDouble())
                .isEqualTo(25.0);
        JsonNode impact = MAPPER.readTree(mvc.perform(get("/api/v1/impact").param("service", "isolated"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        assertThat(impact.get("impacted")).isEmpty();
        assertThat(impact.at("/summary/riskScore").asDouble()).isEqualTo(25.0);
    }

    @Test
    void emptyGraphIs503() throws Exception {
        when(reader.services()).thenReturn(List.of());

        mvc.perform(get("/api/v1/criticality"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    private JsonNode json(String path) throws Exception {
        return MAPPER.readTree(mvc.perform(get(path))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    private static void assertCounts(JsonNode rows, String service, int certain, int potential) {
        JsonNode row = ImpactApiTest.find(rows, service);
        assertThat(row.get("certainImpact").asInt()).as(service).isEqualTo(certain);
        assertThat(row.get("potentialImpact").asInt()).as(service).isEqualTo(potential);
    }

    private static void assertDecimals(double value, int decimals) {
        double scaled = value * Math.pow(10, decimals);
        assertThat(Math.abs(scaled - Math.rint(scaled))).as("%s en fazla %d ondalık", value, decimals)
                .isLessThan(1e-6);
    }
}
