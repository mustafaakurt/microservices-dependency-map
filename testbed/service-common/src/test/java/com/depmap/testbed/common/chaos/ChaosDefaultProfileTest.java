package com.depmap.testbed.common.chaos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.testbed.common.testapp.TestApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Profil verilmediğinde (varsayılan) chaos tamamen kapalıdır. */
@SpringBootTest(classes = TestApplication.class)
@AutoConfigureMockMvc
class ChaosDefaultProfileTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ApplicationContext context;

    @Test
    void chaosEndpointReturns404() throws Exception {
        mvc.perform(post("/admin/chaos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latencyMs\":500,\"errorRatePercent\":100}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void noChaosBeansAreLoaded() {
        assertThat(context.getBeansOfType(ChaosEngine.class)).isEmpty();
        assertThat(context.getBeansOfType(ChaosFilter.class)).isEmpty();
        assertThat(context.getBeansOfType(ChaosRecordInterceptor.class)).isEmpty();
    }

    @Test
    void requestsAreServedNormally() throws Exception {
        mvc.perform(get("/api/ping")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
