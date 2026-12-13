package com.depmap.api;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.depmap.adapter.Source;
import com.depmap.graph.GraphCounts;
import com.depmap.ingest.IngestService;
import com.depmap.ingest.IngestState;
import com.depmap.ingest.IngestStatus;
import com.depmap.ingest.SourceState;
import com.depmap.ingest.TriggerResult;
import com.depmap.testsupport.JsonShape;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/** POST /api/v1/ingest/refresh ve GET /api/v1/ingest/status (E3); tur orkestrasyonu sahte. */
@WebMvcTest(controllers = IngestController.class)
class IngestApiTest {

    private static final Instant LAST_RUN = Instant.parse("2026-12-13T10:00:00Z");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    IngestService ingest;

    @Test
    void refreshStartsRoundInBackgroundWith202() throws Exception {
        when(ingest.trigger()).thenReturn(TriggerResult.STARTED);

        mvc.perform(post("/api/v1/ingest/refresh"))
                .andExpect(status().isAccepted())
                .andExpect(content().string(""));
    }

    @Test
    void refreshWhileRunningIs409IngestRunningInErrorFormat() throws Exception {
        when(ingest.trigger()).thenReturn(TriggerResult.ALREADY_RUNNING);

        mvc.perform(post("/api/v1/ingest/refresh"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INGEST_RUNNING"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.hint").isNotEmpty());
    }

    @Test
    void statusAfterRoundMatchesContractExample() throws Exception {
        when(ingest.status()).thenReturn(afterRound(Map.of(Source.TRACE, SourceState.OK,
                Source.STATIC, SourceState.OK, Source.MANUAL, SourceState.OK), List.of()));

        JsonShape.assertSameShape(statusJson(), "ingest-status.json");
    }

    @Test
    void statusBeforeFirstRoundMatchesInitialExample() throws Exception {
        when(ingest.status()).thenReturn(new IngestStatus(IngestState.IDLE, null, null, 15, Map.of(), null,
                List.of(), false));

        JsonShape.assertSameShape(statusJson(), "ingest-status-initial.json");
        mvc.perform(get("/api/v1/ingest/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.graphReady").value(false))
                .andExpect(jsonPath("$.lastRunAt").isEmpty())
                .andExpect(jsonPath("$.lastRunDurationMs").isEmpty())
                .andExpect(jsonPath("$.counts").isEmpty());
    }

    @Test
    void statusShowsFailedSourceNextToOkSourcesAndWarnings() throws Exception {
        when(ingest.status()).thenReturn(afterRound(Map.of(Source.TRACE, SourceState.FAILED,
                Source.STATIC, SourceState.OK, Source.MANUAL, SourceState.OK),
                List.of("TRACE kaynağı okunamadı: bağlantı reddedildi")));

        mvc.perform(get("/api/v1/ingest/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("IDLE"))
                .andExpect(jsonPath("$.sources.TRACE").value("FAILED"))
                .andExpect(jsonPath("$.sources.STATIC").value("OK"))
                .andExpect(jsonPath("$.sources.MANUAL").value("OK"))
                .andExpect(jsonPath("$.warnings[0]").value("TRACE kaynağı okunamadı: bağlantı reddedildi"))
                .andExpect(jsonPath("$.lastRunAt").value("2026-12-13T10:00:00Z"))
                .andExpect(jsonPath("$.counts.dependsOn").value(11));
    }

    private String statusJson() throws Exception {
        return mvc.perform(get("/api/v1/ingest/status")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private static IngestStatus afterRound(Map<Source, SourceState> sources, List<String> warnings) {
        return new IngestStatus(IngestState.IDLE, LAST_RUN, 3200L, 15, sources, new GraphCounts(8, 13, 11),
                warnings, true);
    }
}
