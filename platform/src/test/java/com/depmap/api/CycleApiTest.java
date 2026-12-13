package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.testsupport.GroundTruthGraph;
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

/** GET /api/v1/cycles: boyutu 1'den büyük SCC'ler ve iç kenarları (E2). */
@WebMvcTest(controllers = GraphController.class)
@Import(ApiTestConfig.class)
class CycleApiTest {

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
        JsonShape.assertSameShape(cycles().toString(), "cycles.json");
    }

    @Test
    void groundTruthHasTwoCyclesWithTheirInternalEdges() throws Exception {
        // ground-truth.yaml: {account, customer} ve #9 ile kapanan {ledger, notification, transfer}.
        JsonNode cycles = cycles();

        assertThat(cycles).hasSize(2);
        assertThat(cycles.get(0).get("id").asInt()).isEqualTo(1);
        assertThat(cycles.get(0).get("services")).extracting(JsonNode::asText).containsExactly("account", "customer");
        assertThat(cycles.get(0).get("edges")).extracting(e -> e.get("id").asText())
                .containsExactlyInAnyOrder("account->customer", "customer->account");
        assertThat(cycles.get(1).get("id").asInt()).isEqualTo(2);
        assertThat(cycles.get(1).get("services")).extracting(JsonNode::asText)
                .containsExactly("ledger", "notification", "transfer");
        assertThat(cycles.get(1).get("edges")).extracting(e -> e.get("id").asText())
                .containsExactlyInAnyOrder("ledger->transfer", "notification->ledger", "transfer->notification");
        JsonNode hidden = ImpactApiTest.find(cycles.get(1).get("edges"), "id", "transfer->notification");
        assertThat(hidden.get("class").asText()).isEqualTo("POTANSIYEL");
    }

    @Test
    void noCycleGivesEmptyList() throws Exception {
        when(reader.dependencies()).thenReturn(GroundTruthGraph.full().stream()
                .filter(d -> d.from().equals("channel-api")).toList());

        assertThat(cycles()).isEmpty();
    }

    @Test
    void emptyGraphIs503() throws Exception {
        when(reader.services()).thenReturn(List.of());

        mvc.perform(get("/api/v1/cycles"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("GRAPH_NOT_READY"));
    }

    private JsonNode cycles() throws Exception {
        JsonNode body = MAPPER.readTree(mvc.perform(get("/api/v1/cycles")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(body.isArray()).isTrue();
        return body;
    }
}
