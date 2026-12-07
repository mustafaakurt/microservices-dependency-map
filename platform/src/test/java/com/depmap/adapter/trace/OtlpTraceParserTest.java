package com.depmap.adapter.trace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.depmap.testsupport.TempoFixtures;

/** Tempo /api/v2/traces yanıtını sade span modeline çevirme. */
class OtlpTraceParserTest {

    @Test
    void parsesRealTempoTraceFixtures() {
        List<TraceSpan> all = new ArrayList<>();
        for (Path file : TempoFixtures.traceFiles("load")) {
            all.addAll(OtlpTraceParser.parse(TempoFixtures.read(file)));
        }

        assertThat(all).isNotEmpty();
        assertThat(all).allSatisfy(s -> {
            assertThat(s.traceId()).isNotBlank();
            assertThat(s.spanId()).isNotBlank();
            assertThat(s.service()).isNotBlank();
            assertThat(s.endNanos()).isGreaterThanOrEqualTo(s.startNanos());
        });
        Set<String> services = all.stream().map(TraceSpan::service).collect(Collectors.toSet());
        assertThat(services).contains("channel-api", "customer", "account", "transfer", "fraud", "ledger",
                "notification");
        assertThat(all).anySatisfy(s -> {
            assertThat(s.service()).isEqualTo("transfer");
            assertThat(s.kind()).isEqualTo(TraceSpan.Kind.PRODUCER);
            assertThat(s.attribute("messaging.destination.name")).isEqualTo("transfer.completed");
        });
        // Parent bağlantısı servisler arasında kurulabiliyor: her SERVER span'inin bir CLIENT parent'ı var mı.
        Map<String, TraceSpan> byId = all.stream()
                .collect(Collectors.toMap(s -> s.traceId() + "/" + s.spanId(), s -> s, (a, b) -> a));
        assertThat(all).anySatisfy(s -> {
            assertThat(s.kind()).isEqualTo(TraceSpan.Kind.SERVER);
            TraceSpan parent = byId.get(s.traceId() + "/" + s.parentSpanId());
            assertThat(parent).isNotNull();
            assertThat(parent.kind()).isEqualTo(TraceSpan.Kind.CLIENT);
            assertThat(parent.service()).isNotEqualTo(s.service());
        });
    }

    @Test
    void readsAttributeValueTypesStatusAndRootSpan() {
        String json = """
                {"trace":{"resourceSpans":[{"resource":{"attributes":[
                  {"key":"service.name","value":{"stringValue":"transfer"}}]},
                 "scopeSpans":[{"scope":{"name":"x"},"spans":[
                  {"traceId":"AAEC","spanId":"AQ==","name":"POST","kind":"SPAN_KIND_CLIENT",
                   "startTimeUnixNano":"1000","endTimeUnixNano":"3000",
                   "attributes":[{"key":"http.response.status_code","value":{"intValue":"503"}},
                                 {"key":"ratio","value":{"doubleValue":0.5}},
                                 {"key":"flag","value":{"boolValue":true}}],
                   "status":{"code":"STATUS_CODE_ERROR"}},
                  {"traceId":"AAEC","spanId":"Ag==","parentSpanId":"AQ==","name":"x",
                   "kind":"SPAN_KIND_INTERNAL","startTimeUnixNano":"1500","endTimeUnixNano":"1600","status":{}}
                 ]}]}]}}
                """;

        List<TraceSpan> spans = OtlpTraceParser.parse(json);

        assertThat(spans).hasSize(2);
        TraceSpan client = spans.get(0);
        assertThat(client.service()).isEqualTo("transfer");
        assertThat(client.kind()).isEqualTo(TraceSpan.Kind.CLIENT);
        assertThat(client.parentSpanId()).isNull();
        assertThat(client.statusError()).isTrue();
        assertThat(client.attribute("http.response.status_code")).isEqualTo("503");
        assertThat(client.attribute("ratio")).isEqualTo("0.5");
        assertThat(client.attribute("flag")).isEqualTo("true");
        assertThat(client.startNanos()).isEqualTo(1000L);
        assertThat(client.endNanos()).isEqualTo(3000L);
        TraceSpan internal = spans.get(1);
        assertThat(internal.parentSpanId()).isEqualTo("AQ==");
        assertThat(internal.statusError()).isFalse();
        assertThat(internal.kind()).isEqualTo(TraceSpan.Kind.INTERNAL);
    }

    @Test
    void malformedResponseIsSourceError() {
        assertThatThrownBy(() -> OtlpTraceParser.parse("{bozuk"))
                .isInstanceOf(TraceSourceException.class);
        assertThatThrownBy(() -> OtlpTraceParser.parse("{\"batches\":[]}"))
                .isInstanceOf(TraceSourceException.class)
                .hasMessageContaining("trace");
    }
}
