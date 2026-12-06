package com.depmap.testbed.common.chaos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.testbed.common.testapp.TestApplication;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(classes = TestApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("demo")
class ChaosDemoProfileTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ChaosSettings settings;

    @AfterEach
    void reset() {
        settings.update(0, 0);
    }

    private void setChaos(long latencyMs, int errorRatePercent) throws Exception {
        mvc.perform(post("/admin/chaos").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latencyMs\":" + latencyMs + ",\"errorRatePercent\":" + errorRatePercent + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latencyMs").value(latencyMs))
                .andExpect(jsonPath("$.errorRatePercent").value(errorRatePercent));
    }

    @Test
    void latencyIsApplied() throws Exception {
        setChaos(500, 0);

        long start = System.nanoTime();
        mvc.perform(get("/api/ping")).andExpect(status().isOk());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isGreaterThanOrEqualTo(500);
    }

    @Test
    void fullErrorRateFailsEveryRequest() throws Exception {
        setChaos(0, 100);

        for (int i = 0; i < 20; i++) {
            mvc.perform(get("/api/ping"))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.code").value("CHAOS_INJECTED"));
        }
    }

    @Test
    void zeroErrorRateLetsRequestsThrough() throws Exception {
        setChaos(0, 0);

        for (int i = 0; i < 20; i++) {
            mvc.perform(get("/api/ping")).andExpect(status().isOk());
        }
    }

    @Test
    void latencyAndErrorTogether() throws Exception {
        setChaos(500, 100);

        long start = System.nanoTime();
        mvc.perform(get("/api/ping")).andExpect(status().isInternalServerError());
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isGreaterThanOrEqualTo(500);
    }

    @Test
    void healthStaysUpUnderFullErrorRate() throws Exception {
        setChaos(500, 100);

        long start = System.nanoTime();
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertThat(elapsedMs).isLessThan(500);
    }

    @Test
    void invalidValuesAreRejected() throws Exception {
        String[] bodies = {
                "{\"latencyMs\":-1,\"errorRatePercent\":0}",
                "{\"latencyMs\":0,\"errorRatePercent\":101}",
                "{\"latencyMs\":0,\"errorRatePercent\":-5}",
                "{\"latencyMs\":0}"
        };
        for (String body : bodies) {
            mvc.perform(post("/admin/chaos").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        assertThat(settings.get()).isEqualTo(ChaosSettings.Snapshot.NONE);
    }

    @Test
    void kafkaInterceptorIsRegistered(@Autowired ChaosRecordInterceptor interceptor) {
        assertThat(interceptor).isNotNull();
    }
}
