package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.api.dto.GraphResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;

/** API'deki tüm zamanlar saniye hassasiyetinde ISO 8601 UTC yazılır; ayar tek yerdedir (E4). */
@JsonTest
class InstantJsonTest {

    @Autowired
    ObjectMapper mapper;

    @Test
    void instantIsWrittenWithSecondPrecisionInUtc() throws Exception {
        Instant withNanos = Instant.parse("2026-12-03T20:10:00.123456789Z");

        assertThat(mapper.writeValueAsString(withNanos)).isEqualTo("\"2026-12-03T20:10:00Z\"");
    }

    @Test
    void wholeSecondInstantKeepsSameText() throws Exception {
        assertThat(mapper.writeValueAsString(Instant.parse("2026-12-03T20:10:00Z")))
                .isEqualTo("\"2026-12-03T20:10:00Z\"");
    }

    @Test
    void responseRecordsUseTheSameFormatAndKeepNull() throws Exception {
        String json = mapper.writeValueAsString(
                new GraphResponse(List.of(), List.of(), Instant.parse("2026-12-03T20:10:00.5Z")));

        assertThat(json).contains("\"generatedAt\":\"2026-12-03T20:10:00Z\"");
        assertThat(mapper.writeValueAsString(new GraphResponse(List.of(), List.of(), null)))
                .contains("\"generatedAt\":null");
    }
}
