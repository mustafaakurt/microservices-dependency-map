package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.depmap.graph.GraphReader;
import com.depmap.ingest.IngestService;
import com.depmap.testsupport.GroundTruthReader;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Tüm /api/v1 hataları sözleşme bölüm 1'deki tek biçimdedir: status, code, message, hint (E4).
 * /api/v1 dışındaki yollar Spring'in kendi biçiminde kalır.
 */
@WebMvcTest(controllers = {ImpactController.class, IngestController.class})
@Import({ApiTestConfig.class, ErrorFormatApiTest.ProbeController.class})
class ErrorFormatApiTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GraphReader reader;

    @MockitoBean
    IngestService ingest;

    @BeforeEach
    void groundTruthGraph() {
        GroundTruthReader.stub(reader);
    }

    @Test
    void missingServiceIsInvalidParameter() throws Exception {
        assertError(get("/api/v1/impact"), 400, "INVALID_PARAMETER");
    }

    @Test
    void depthOutsideRangeIsInvalidParameterWithRangeInHint() throws Exception {
        JsonNode body = assertError(get("/api/v1/impact").param("service", "account").param("depth", "0"),
                400, "INVALID_PARAMETER");
        assertThat(body.get("hint").asText()).contains("1 ile 10");
    }

    @Test
    void nonNumericDepthIsInvalidParameterWithRangeInHint() throws Exception {
        JsonNode body = assertError(get("/api/v1/impact").param("service", "account").param("depth", "abc"),
                400, "INVALID_PARAMETER");
        assertThat(body.get("message").asText()).contains("abc");
        assertThat(body.get("hint").asText()).contains("1 ile 10");
    }

    @Test
    void missingRequiredParameterIsInvalidParameter() throws Exception {
        JsonNode body = assertError(get("/api/v1/probe/required"), 400, "INVALID_PARAMETER");
        assertThat(body.get("message").asText()).contains("name");
    }

    @Test
    void unknownServiceIsServiceNotFound() throws Exception {
        JsonNode body = assertError(get("/api/v1/impact").param("service", "acount"), 404, "SERVICE_NOT_FOUND");
        assertThat(body.get("hint").asText()).contains("account");
    }

    @Test
    void emptyGraphIsGraphNotReady() throws Exception {
        GroundTruthReader.stub(reader, List.of());
        assertError(get("/api/v1/impact").param("service", "account"), 503, "GRAPH_NOT_READY");
    }

    @Test
    void unknownApiPathIsNotFound() throws Exception {
        JsonNode body = assertError(get("/api/v1/nope"), 404, "NOT_FOUND");
        assertThat(body.get("message").asText()).contains("/api/v1/nope");
    }

    @Test
    void unsupportedMethodIsMethodNotAllowed() throws Exception {
        JsonNode body = assertError(post("/api/v1/impact"), 405, "METHOD_NOT_ALLOWED");
        assertThat(body.get("message").asText()).contains("POST");
        assertThat(body.get("hint").asText()).contains("GET");
        assertError(delete("/api/v1/ingest/refresh"), 405, "METHOD_NOT_ALLOWED");
    }

    @Test
    void unexpectedFailureIsInternalErrorWithoutDetails() throws Exception {
        when(reader.services()).thenThrow(new IllegalStateException("gizli-ayrinti-42"));

        MockHttpServletResponse response = mvc.perform(get("/api/v1/impact").param("service", "account"))
                .andReturn().getResponse();
        JsonNode body = errorBody(response, 500, "INTERNAL_ERROR");

        assertThat(body.get("message").asText()).isEqualTo("Beklenmeyen bir hata oluştu");
        String raw = response.getContentAsString();
        assertThat(raw).doesNotContain("IllegalStateException", "gizli-ayrinti-42", "java.lang", "at com.depmap",
                "trace");
    }

    @Test
    void pathsOutsideApiKeepSpringDefaults() throws Exception {
        MockHttpServletResponse response = mvc.perform(get("/nope")).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getContentAsString()).doesNotContain("\"code\"");
    }

    private JsonNode assertError(RequestBuilder request, int status, String code) throws Exception {
        return errorBody(mvc.perform(request).andReturn().getResponse(), status, code);
    }

    private static JsonNode errorBody(MockHttpServletResponse response, int status, String code) throws Exception {
        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = MAPPER.readTree(response.getContentAsString());
        List<String> fields = new java.util.ArrayList<>();
        body.fieldNames().forEachRemaining(fields::add);
        assertThat(fields).containsExactly("status", "code", "message", "hint");
        assertThat(body.get("status").asInt()).isEqualTo(status);
        assertThat(body.get("code").asText()).isEqualTo(code);
        assertThat(body.get("message").asText()).isNotBlank();
        return body;
    }

    /** Zorunlu parametresi olan bir uç; gerçek uçların hiçbiri Spring'in zorunluluk denetimini kullanmıyor. */
    @RestController
    static class ProbeController {

        @GetMapping("/api/v1/probe/required")
        String required(@RequestParam String name) {
            return name;
        }
    }
}
