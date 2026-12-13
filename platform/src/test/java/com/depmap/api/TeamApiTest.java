package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.testsupport.GroundTruthReader;
import com.depmap.testsupport.JsonShape;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** GET /api/v1/teams: /impact teams[] ile aynı gruplama kuralı (E2). */
@WebMvcTest(controllers = {TeamController.class, ImpactController.class})
@Import(ApiTestConfig.class)
class TeamApiTest {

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
        JsonShape.assertSameShape(body(get("/api/v1/teams")).toString(), "teams.json");
    }

    @Test
    void everyServiceIsInExactlyOneTeamSortedByTeamName() throws Exception {
        JsonNode teams = body(get("/api/v1/teams"));

        List<String> names = new ArrayList<>();
        List<String> services = new ArrayList<>();
        teams.forEach(t -> {
            names.add(t.get("team").asText());
            t.get("services").forEach(s -> services.add(s.asText()));
        });
        assertThat(names).isSorted().doesNotHaveDuplicates();
        assertThat(services).doesNotHaveDuplicates().containsExactlyInAnyOrder("account", "channel-api",
                "core-banking", "customer", "fraud", "ledger", "notification", "transfer");

        JsonNode hesap = ImpactApiTest.find(teams, "team", "Hesap Ekibi");
        assertThat(hesap.get("contact").asText()).isEqualTo("#hesap-ekibi");
        assertThat(hesap.get("domains")).extracting(JsonNode::asText).containsExactly("Hesaplar");
        assertThat(hesap.get("services")).extracting(JsonNode::asText)
                .containsExactly("account", "core-banking", "ledger");
    }

    @Test
    void sameTeamHasSameContactInImpactAndTeams() throws Exception {
        JsonNode teams = body(get("/api/v1/teams"));
        JsonNode impactTeams = body(get("/api/v1/impact").param("service", "account")).get("teams");

        assertThat(impactTeams).isNotEmpty();
        for (JsonNode t : impactTeams) {
            JsonNode same = ImpactApiTest.find(teams, "team", t.get("team").asText());
            assertThat(same.get("contact")).as(t.get("team").asText()).isEqualTo(t.get("contact"));
        }
    }

    @Test
    void teamParameterFiltersByExactName() throws Exception {
        JsonNode teams = body(get("/api/v1/teams").param("team", "Hesap Ekibi"));

        assertThat(teams).hasSize(1);
        assertThat(teams.get(0).get("team").asText()).isEqualTo("Hesap Ekibi");
        assertThat(body(get("/api/v1/teams").param("team", "Olmayan Ekip"))).isEmpty();
    }

    @Test
    void emptyGraphIs503() throws Exception {
        when(reader.services()).thenReturn(List.of());

        mvc.perform(get("/api/v1/teams"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    private JsonNode body(MockHttpServletRequestBuilder request) throws Exception {
        return MAPPER.readTree(mvc.perform(request).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }
}
