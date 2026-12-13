package com.depmap.api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.graph.GraphReader;
import com.depmap.testsupport.JsonShape;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** GET /api/v1/config: geçerli analiz parametreleri, graf gerekmez (E2). */
@WebMvcTest(controllers = ConfigController.class)
@Import(ApiTestConfig.class)
class ConfigApiTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GraphReader reader;

    @Test
    void responseFieldsMatchContractExample() throws Exception {
        JsonShape.assertSameShape(mvc.perform(get("/api/v1/config")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), "config.json");
    }

    @Test
    void returnsConfiguredValuesAndMaxDepth() throws Exception {
        // Neo4j'de veri olmasa da döner: reader hiç çağrılmaz (sahte okuyucu boş liste verir).
        mvc.perform(get("/api/v1/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analysis.defaultDepth").value(5))
                .andExpect(jsonPath("$.analysis.maxDepth").value(10))
                .andExpect(jsonPath("$.analysis.certainThreshold").value(7))
                .andExpect(jsonPath("$.analysis.spofImpactRatio").value(0.70))
                .andExpect(jsonPath("$.confidence.traceScore").value(7))
                .andExpect(jsonPath("$.confidence.staticScore").value(3))
                .andExpect(jsonPath("$.risk.weights.impact").value(35))
                .andExpect(jsonPath("$.risk.weights.callVolume").value(10))
                .andExpect(jsonPath("$.risk.levels.high").value(70.0))
                .andExpect(jsonPath("$.risk.tierFactors.tier2").value(0.6))
                .andExpect(jsonPath("$.catalog.defaultTier").value(2));
    }
}
