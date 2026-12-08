package com.depmap.adapter.trace;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Tempo {@code /api/v2/traces/{id}} yanıtını (OTLP JSON: {@code trace.resourceSpans}) sade span
 * listesine çevirir. Servis adı resource'taki {@code service.name} özniteliğinden gelir.
 */
public final class OtlpTraceParser {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final String UNKNOWN_SERVICE = "unknown_service";

    private OtlpTraceParser() {
    }

    public static List<TraceSpan> parse(String json) {
        JsonNode root;
        try {
            root = MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new TraceSourceException("Tempo trace yanıtı JSON değil: " + e.getOriginalMessage(), e);
        }
        JsonNode resourceSpans = root == null ? null : root.path("trace").get("resourceSpans");
        if (resourceSpans == null || !resourceSpans.isArray()) {
            throw new TraceSourceException("Tempo trace yanıtında trace.resourceSpans yok (v2 API bekleniyor)");
        }
        List<TraceSpan> spans = new ArrayList<>();
        for (JsonNode rs : resourceSpans) {
            String service = attributes(rs.path("resource").path("attributes")).getOrDefault("service.name",
                    UNKNOWN_SERVICE);
            for (JsonNode ss : rs.path("scopeSpans")) {
                for (JsonNode span : ss.path("spans")) {
                    spans.add(toSpan(span, service));
                }
            }
        }
        return spans;
    }

    private static TraceSpan toSpan(JsonNode span, String service) {
        String parent = span.path("parentSpanId").asText("");
        return new TraceSpan(
                span.path("traceId").asText(),
                span.path("spanId").asText(),
                parent.isEmpty() ? null : parent,
                service,
                kind(span.path("kind").asText("")),
                span.path("startTimeUnixNano").asLong(),
                span.path("endTimeUnixNano").asLong(),
                "STATUS_CODE_ERROR".equals(span.path("status").path("code").asText("")),
                attributes(span.path("attributes")));
    }

    private static TraceSpan.Kind kind(String value) {
        String name = value.startsWith("SPAN_KIND_") ? value.substring("SPAN_KIND_".length()) : value;
        try {
            return TraceSpan.Kind.valueOf(name);
        } catch (IllegalArgumentException e) {
            return TraceSpan.Kind.UNSPECIFIED;
        }
    }

    /** OTLP AnyValue (stringValue, intValue, doubleValue, boolValue) metne çevrilir; dizi ve map atlanır. */
    private static Map<String, String> attributes(JsonNode list) {
        Map<String, String> result = new HashMap<>();
        for (JsonNode attr : list) {
            JsonNode value = attr.path("value");
            for (String field : List.of("stringValue", "intValue", "doubleValue", "boolValue")) {
                JsonNode v = value.get(field);
                if (v != null && !v.isNull()) {
                    result.put(attr.path("key").asText(), v.asText());
                    break;
                }
            }
        }
        return result;
    }
}
