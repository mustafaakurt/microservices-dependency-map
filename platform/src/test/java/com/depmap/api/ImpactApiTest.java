package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.graph.GraphUnavailableException;
import com.depmap.graph.ServiceNode;
import com.depmap.merge.EdgeClass;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.GroundTruthReader;
import com.depmap.testsupport.JsonShape;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Comparator;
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

/** GET /api/v1/impact: sözleşme, ground truth sonucu ve hata kodları (E1). */
@WebMvcTest(controllers = {ImpactController.class, ServiceController.class})
@Import(ApiTestConfig.class)
class ImpactApiTest {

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
        String body = mvc.perform(get("/api/v1/impact").param("service", "account"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        JsonShape.assertSameShape(body, "impact.json");
    }

    @Test
    void accountHasSixCertainImpactsAsInGroundTruth() throws Exception {
        JsonNode body = impact("account");

        List<GroundTruth.ClassifiedImpact> expected = new ArrayList<>(GroundTruth.classifiedImpactOf("account"));
        expected.sort(Comparator.comparingInt(GroundTruth.ClassifiedImpact::distance)
                .thenComparing(GroundTruth.ClassifiedImpact::service));
        List<GroundTruth.ClassifiedImpact> actual = new ArrayList<>();
        body.get("impacted").forEach(i -> actual.add(new GroundTruth.ClassifiedImpact(i.get("service").asText(),
                i.get("distance").asInt(), EdgeClass.valueOf(i.get("class").asText()))));

        assertThat(actual).containsExactlyElementsOf(expected);
        assertThat(body.at("/summary/certainCount").asInt()).isEqualTo(6);
        assertThat(body.at("/summary/potentialCount").asInt()).isZero();
        assertThat(body.get("service").asText()).isEqualTo("account");
        assertThat(body.get("granularity").asText()).isEqualTo("SERVICE");
        assertThat(body.get("endpoint").isNull()).isTrue();
        assertThat(body.get("warnings")).isEmpty();
        assertThat(body.get("generatedAt").asText()).isEqualTo("2026-12-13T10:00:00Z");
    }

    @Test
    void impactedServicesCarryOwnershipFromGraph() throws Exception {
        JsonNode ledger = find(impact("account").get("impacted"), "ledger");

        assertThat(ledger.get("team").asText()).isEqualTo("Hesap Ekibi");
        assertThat(ledger.get("domain").asText()).isEqualTo("Hesaplar");
        assertThat(ledger.get("contact").asText()).isEqualTo("#hesap-ekibi");
        assertThat(ledger.get("tier").asInt()).isEqualTo(2);
        assertThat(ledger.get("path")).extracting(JsonNode::asText)
                .containsExactly("ledger", "transfer", "account");
    }

    @Test
    void summaryCarriesRiskSpofAndCycleOfChangedService() throws Exception {
        JsonNode summary = impact("account").get("summary");

        // Analiz Kuralları bölüm 8: account SPOF adayı (6/7) ve account-customer döngüsünün üyesi.
        assertThat(summary.get("spofCandidate").asBoolean()).isTrue();
        assertThat(summary.get("inCycle").asBoolean()).isTrue();
        assertThat(summary.get("truncated").asBoolean()).isFalse();
        assertThat(summary.get("riskScore").isNumber()).isTrue();
        assertThat(summary.get("riskLevel").asText()).isIn("YUKSEK", "ORTA", "DUSUK");
    }

    @Test
    void riskBreakdownHasFiveFactorsWhosePointsAddUpToScore() throws Exception {
        JsonNode body = impact("account");

        List<String> factors = new ArrayList<>();
        double points = 0;
        for (JsonNode f : body.get("riskBreakdown")) {
            factors.add(f.get("factor").asText());
            points += f.get("points").asDouble();
        }
        assertThat(factors).containsExactly("E", "T", "F", "B", "V");
        // Puanlar bir ondalığa yuvarlanır; beş yuvarlamanın toplam sapması en fazla 0,25.
        assertThat(points).isCloseTo(body.at("/summary/riskScore").asDouble(), within(0.25));
    }

    @Test
    void teamsGroupImpactedServicesWithContact() throws Exception {
        JsonNode body = impact("account");

        JsonNode teams = body.get("teams");
        assertThat(body.at("/summary/impactedTeams").asInt()).isEqualTo(teams.size());
        Set<String> grouped = new HashSet<>();
        Set<String> teamNames = new HashSet<>();
        for (JsonNode t : teams) {
            assertThat(teamNames.add(t.get("team").asText())).as("ekip bir kez listelenir").isTrue();
            assertThat(t.get("contact").asText()).isNotBlank();
            for (JsonNode s : t.get("services")) {
                JsonNode impacted = find(body.get("impacted"), s.asText());
                assertThat(impacted.get("team").asText()).isEqualTo(t.get("team").asText());
                assertThat(impacted.get("contact").asText()).isEqualTo(t.get("contact").asText());
                grouped.add(s.asText());
            }
        }
        assertThat(grouped).hasSize(body.get("impacted").size());
        assertThat(find(teams, "team", "Hesap Ekibi").get("services")).extracting(JsonNode::asText)
                .containsExactly("ledger");
    }

    @Test
    void depthDefaultsToConfiguredValue() throws Exception {
        assertThat(impact("account").get("depth").asInt()).isEqualTo(5);
    }

    @Test
    void depthLimitsImpactAndReportsTruncation() throws Exception {
        // Analiz Kuralları bölüm 8: derinlik 1'de account için yalnızca doğrudan etkilenenler, truncated true.
        JsonNode body = MAPPER.readTree(mvc.perform(get("/api/v1/impact").param("service", "account")
                .param("depth", "1")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());

        assertThat(body.get("impacted")).extracting(i -> i.get("service").asText())
                .containsExactly("channel-api", "customer", "transfer");
        assertThat(body.at("/summary/truncated").asBoolean()).isTrue();
        assertThat(body.get("depth").asInt()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "11", "-1", "abc"})
    void invalidDepthIs400(String depth) throws Exception {
        mvc.perform(get("/api/v1/impact").param("service", "account").param("depth", depth))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.hint").isNotEmpty());
    }

    @Test
    void missingServiceIs400() throws Exception {
        mvc.perform(get("/api/v1/impact"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
        mvc.perform(get("/api/v1/impact").param("service", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"));
    }

    @Test
    void unknownServiceIs404WithSimilarName() throws Exception {
        String body = mvc.perform(get("/api/v1/impact").param("service", "acount"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Servis bulunamadi: acount"))
                .andExpect(jsonPath("$.hint").value("Benzer servis: account"))
                .andReturn().getResponse().getContentAsString();

        JsonShape.assertSameShape(body, "error.json");
    }

    @Test
    void endpointFallsBackToServiceLevelWithWarning() throws Exception {
        JsonNode body = MAPPER.readTree(mvc.perform(get("/api/v1/impact").param("service", "account")
                .param("endpoint", "GET /accounts/{id}")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        assertThat(body.get("endpoint").asText()).isEqualTo("GET /accounts/{id}");
        assertThat(body.get("granularity").asText()).isEqualTo("SERVICE");
        assertThat(body.get("warnings")).extracting(JsonNode::asText)
                .containsExactly("endpoint seviyesi analiz henüz yok, servis seviyesine düşüldü");
        assertThat(body.at("/summary/certainCount").asInt()).isEqualTo(6);
    }

    @Test
    void missingTierIsWarnedAndReturnedAsNull() throws Exception {
        List<ServiceNode> services = new ArrayList<>(GroundTruthReader.services());
        services.replaceAll(s -> s.name().equals("fraud")
                ? new ServiceNode("fraud", s.team(), s.domain(), s.contact(), null, s.external()) : s);
        GroundTruthReader.stub(reader, services);

        JsonNode body = impact("account");

        assertThat(find(body.get("impacted"), "fraud").get("tier").isNull()).isTrue();
        assertThat(body.get("warnings")).hasSize(1);
        assertThat(body.get("warnings").get(0).asText()).contains("fraud").contains("tier");
    }

    @Test
    void emptyGraphIs503() throws Exception {
        when(reader.services()).thenReturn(List.of());

        mvc.perform(get("/api/v1/impact").param("service", "account"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"))
                .andExpect(jsonPath("$.hint").isNotEmpty());
    }

    @Test
    void unreachableNeo4jIs503NotRaw500() throws Exception {
        when(reader.services()).thenThrow(new GraphUnavailableException("Neo4j'ye ulaşılamıyor",
                new RuntimeException("connection refused")));

        mvc.perform(get("/api/v1/impact").param("service", "account"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    private JsonNode impact(String service) throws Exception {
        return MAPPER.readTree(mvc.perform(get("/api/v1/impact").param("service", service))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    static JsonNode find(JsonNode array, String service) {
        return find(array, "service", service);
    }

    static JsonNode find(JsonNode array, String field, String value) {
        for (JsonNode n : array) {
            if (value.equals(n.get(field).asText())) {
                return n;
            }
        }
        throw new AssertionError(field + "=" + value + " bulunamadı: " + array);
    }
}
