package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;

import com.depmap.config.ApiWebConfiguration;
import com.depmap.config.PlatformProperties;
import com.depmap.graph.GraphReader;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** CORS izinli kaynakları CORS_ALLOWED_ORIGINS'ten gelir (sözleşme bölüm 1, E4). */
@WebMvcTest(controllers = ConfigController.class)
@Import({ApiTestConfig.class, ApiWebConfiguration.class, CorsTest.Properties.class})
@TestPropertySource(properties = "CORS_ALLOWED_ORIGINS=http://ui.example:3000,http://other.example")
class CorsTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    GraphReader reader;

    @Test
    void preflightFromAllowedOriginIsAccepted() throws Exception {
        MockHttpServletResponse response = preflight("http://ui.example:3000", "POST");

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo("http://ui.example:3000");
    }

    @Test
    void everyListedOriginIsAllowed() throws Exception {
        MockHttpServletResponse response = mvc.perform(get("/api/v1/config")
                .header(HttpHeaders.ORIGIN, "http://other.example")).andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isEqualTo("http://other.example");
    }

    @Test
    void unlistedOriginIsRejected() throws Exception {
        MockHttpServletResponse response = preflight("http://evil.example", "GET");

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN)).isNull();
    }

    private MockHttpServletResponse preflight(String origin, String method) throws Exception {
        return mvc.perform(options("/api/v1/config")
                        .header(HttpHeaders.ORIGIN, origin)
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, method))
                .andReturn().getResponse();
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EnableConfigurationProperties(PlatformProperties.class)
    static class Properties {
    }
}
