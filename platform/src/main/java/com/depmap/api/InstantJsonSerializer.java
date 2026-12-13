package com.depmap.api;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.boot.jackson.JsonComponent;

/**
 * API'deki tüm zamanları (lastSeen, generatedAt, lastRunAt) saniye hassasiyetinde ISO 8601 UTC yazar, örn.
 * {@code 2026-12-03T20:10:00Z}. Trace zamanları nanosaniyeli gelir; kırpma tek yerde, Jackson'da yapılır.
 */
@JsonComponent
public class InstantJsonSerializer extends JsonSerializer<Instant> {

    @Override
    public void serialize(Instant value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        gen.writeString(value.truncatedTo(ChronoUnit.SECONDS).toString());
    }

    @Override
    public Class<Instant> handledType() {
        return Instant.class;
    }
}
