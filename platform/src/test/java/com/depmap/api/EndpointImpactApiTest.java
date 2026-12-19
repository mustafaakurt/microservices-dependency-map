package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.EndpointCaller;
import com.depmap.graph.GraphReader;
import com.depmap.testsupport.GroundTruthReader;
import com.depmap.testsupport.JsonShape;
import com.depmap.testsupport.TestbedEndpoints;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * GET /api/v1/impact?endpoint=...: endpoint seviyesi etki (D4; Analiz Kuralları bölüm 3 kural 6, API
 * sözleşmesi /impact). Beklenen değerler testbed kaynağından elle türetilen tablodandır
 * ({@link TestbedEndpoints}); ground-truth.yaml yalnızca servis seviyesindedir.
 */
@WebMvcTest(controllers = ImpactController.class)
@Import(ApiTestConfig.class)
class EndpointImpactApiTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final String NO_ENDPOINT_DATA = "bu serviste endpoint verisi yok, servis seviyesine düşüldü";
    private static final String NO_CALLER_OBSERVED = "bu endpoint’i çağıran gözlenmedi";

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GraphReader reader;

    @BeforeEach
    void groundTruthGraph() {
        GroundTruthReader.stub(reader);
    }

    /** D4 planında onaylanan tablo: servis | endpoint | etkilenen:mesafe:sınıf listesi (mesafe, sonra ad). */
    @ParameterizedTest(name = "{0} {1}")
    @CsvSource(delimiter = '|', value = {
        "account      | GET /accounts/{id}/balance | channel-api:1:KESIN transfer:1:KESIN ledger:2:KESIN notification:3:KESIN",
        "account      | GET /accounts/summary      | customer:1:KESIN channel-api:2:KESIN fraud:2:KESIN transfer:3:KESIN ledger:4:KESIN notification:5:KESIN",
        "customer     | GET /customers/{id}        | channel-api:1:KESIN",
        "customer     | GET /customers/{id}/status | account:1:KESIN fraud:1:KESIN channel-api:2:KESIN transfer:2:KESIN ledger:3:KESIN notification:4:KESIN",
        "transfer     | POST /transfers            | channel-api:1:KESIN",
        "fraud        | POST /fraud/check          | transfer:1:KESIN channel-api:2:KESIN ledger:2:KESIN notification:3:KESIN",
        "notification | POST /notifications        | transfer:1:POTANSIYEL channel-api:2:POTANSIYEL ledger:2:POTANSIYEL",
    })
    void endpointImpactMatchesTestbedTable(String service, String endpoint, String expected) throws Exception {
        JsonNode body = impact(service, endpoint);

        List<String> actual = new ArrayList<>();
        body.get("impacted").forEach(i -> actual.add(i.get("service").asText() + ":" + i.get("distance").asInt()
                + ":" + i.get("class").asText()));
        assertThat(actual).containsExactlyElementsOf(Arrays.asList(expected.trim().split("\\s+")));
        assertThat(body.get("granularity").asText()).isEqualTo("ENDPOINT");
        assertThat(body.get("endpoint").asText()).isEqualTo(endpoint);
        assertThat(body.get("warnings")).isEmpty();
    }

    @Test
    void balanceEndpointExcludesCustomerWhichCallsAnotherAccountEndpoint() throws Exception {
        JsonNode serviceLevel = impact("account", null);
        JsonNode endpointLevel = impact("account", "GET /accounts/{id}/balance");

        // Servis seviyesinde customer doğrudan etkilenir (account'a bağımlı); ama customer yalnızca
        // GET /accounts/summary'yi çağırır, balance değişikliğinden etkilenmez.
        assertThat(services(serviceLevel)).hasSize(6).contains("customer");
        assertThat(services(endpointLevel)).hasSize(4).doesNotContain("customer")
                .containsExactly("channel-api", "transfer", "ledger", "notification");
        assertThat(endpointLevel.at("/summary/certainCount").asInt()).isEqualTo(4);
        assertThat(endpointLevel.at("/summary/potentialCount").asInt()).isZero();
    }

    @Test
    void asyncConsumerOfProducingServiceIsNotVisibleAtEndpointLevel() throws Exception {
        // Bilinen sınırlılık (Analiz Kuralları bölüm 3 kural 6): ledger transfer.completed'ı dinler; POST /transfers
        // değişikliği bu mesaj üzerinden yayılsa da endpoint seviyesinde görünmez, servis seviyesinde görünür.
        assertThat(services(impact("transfer", null))).contains("ledger");
        assertThat(services(impact("transfer", "POST /transfers"))).containsExactly("channel-api");
    }

    @Test
    void directStrengthIsCallsEndpointConfidenceAndPathEndsAtChangedService() throws Exception {
        JsonNode body = impact("notification", "POST /notifications");
        int confidence = TestbedEndpoints.of("notification").get(0).callers().stream()
                .filter(c -> c.service().equals("transfer")).mapToInt(EndpointCaller::confidence).findFirst()
                .orElseThrow();

        JsonNode transfer = ImpactApiTest.find(body.get("impacted"), "transfer");
        assertThat(transfer.get("strength").asInt()).isEqualTo(confidence);
        assertThat(transfer.get("path")).extracting(JsonNode::asText).containsExactly("transfer", "notification");
        // Zincirin gücü en zayıf halka: dolaylı etkilenen de bu güveni aşamaz.
        assertThat(ImpactApiTest.find(body.get("impacted"), "channel-api").get("strength").asInt())
                .isLessThanOrEqualTo(confidence);
    }

    @Test
    void summaryRiskIsServiceRiskAndTeamsFollowEndpointImpact() throws Exception {
        JsonNode serviceLevel = impact("account", null);
        JsonNode endpointLevel = impact("account", "GET /accounts/{id}/balance");

        assertThat(endpointLevel.at("/summary/riskScore").asDouble())
                .isEqualTo(serviceLevel.at("/summary/riskScore").asDouble());
        assertThat(endpointLevel.at("/summary/riskLevel").asText())
                .isEqualTo(serviceLevel.at("/summary/riskLevel").asText());
        assertThat(endpointLevel.get("riskBreakdown")).isEqualTo(serviceLevel.get("riskBreakdown"));
        assertThat(endpointLevel.at("/summary/impactedTeams").asInt()).isEqualTo(endpointLevel.get("teams").size());
        List<String> grouped = new ArrayList<>();
        endpointLevel.get("teams").forEach(t -> t.get("services").forEach(s -> grouped.add(s.asText())));
        assertThat(grouped).containsExactlyInAnyOrderElementsOf(services(endpointLevel));
    }

    @Test
    void endpointResponseHasContractShape() throws Exception {
        String body = mvc.perform(request("account", "GET /accounts/{id}/balance"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        JsonShape.assertSameShape(body, "impact.json");
    }

    @Test
    void pathVariablesAndMethodAreNormalized() throws Exception {
        JsonNode body = impact("account", "get /accounts/{accountId}/balance/");

        assertThat(body.get("endpoint").asText()).isEqualTo("GET /accounts/{id}/balance");
        assertThat(services(body)).containsExactly("channel-api", "transfer", "ledger", "notification");
    }

    @Test
    void serviceWithoutEndpointDataFallsBackToServiceLevelWithWarning() throws Exception {
        JsonNode serviceLevel = impact("ledger", null);
        JsonNode body = impact("ledger", "GET /ledger/{id}");

        assertThat(body.get("granularity").asText()).isEqualTo("SERVICE");
        assertThat(body.get("endpoint").asText()).isEqualTo("GET /ledger/{id}");
        assertThat(body.get("warnings")).extracting(JsonNode::asText).containsExactly(NO_ENDPOINT_DATA);
        assertThat(body.get("impacted")).isEqualTo(serviceLevel.get("impacted"));
    }

    @Test
    void endpointWithoutObservedCallersHasEmptyImpactAndWarning() throws Exception {
        JsonNode body = impact("channel-api", "GET /api/customers/{id}");

        assertThat(body.get("granularity").asText()).isEqualTo("ENDPOINT");
        assertThat(body.get("impacted")).isEmpty();
        assertThat(body.get("teams")).isEmpty();
        assertThat(body.at("/summary/certainCount").asInt()).isZero();
        assertThat(body.at("/summary/potentialCount").asInt()).isZero();
        assertThat(body.at("/summary/impactedTeams").asInt()).isZero();
        assertThat(body.get("warnings")).extracting(JsonNode::asText).containsExactly(NO_CALLER_OBSERVED);
    }

    @Test
    void unknownEndpointIs404WithNearestEndpoint() throws Exception {
        String body = mvc.perform(request("account", "GET /accounts/{id}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("ENDPOINT_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("Endpoint bulunamadi: account GET /accounts/{id}"))
                .andExpect(jsonPath("$.hint").value("En yakın endpoint: GET /accounts/{id}/balance"))
                .andReturn().getResponse().getContentAsString();

        JsonShape.assertSameShape(body, "error.json");
    }

    @Test
    void unknownServiceStillWinsOverEndpoint() throws Exception {
        mvc.perform(request("acount", "GET /accounts/{id}/balance"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("SERVICE_NOT_FOUND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/accounts/{id}/balance", "GET", "GET /a /b", "GET accounts"})
    void malformedEndpointIs400(String endpoint) throws Exception {
        mvc.perform(request("account", endpoint))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PARAMETER"))
                .andExpect(jsonPath("$.hint").isNotEmpty());
    }

    private JsonNode impact(String service, String endpoint) throws Exception {
        return MAPPER.readTree(mvc.perform(request(service, endpoint)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static MockHttpServletRequestBuilder request(String service, String endpoint) {
        MockHttpServletRequestBuilder request = get("/api/v1/impact").param("service", service);
        return endpoint == null ? request : request.param("endpoint", endpoint);
    }

    private static List<String> services(JsonNode body) {
        List<String> result = new ArrayList<>();
        body.get("impacted").forEach(i -> result.add(i.get("service").asText()));
        return result;
    }
}
