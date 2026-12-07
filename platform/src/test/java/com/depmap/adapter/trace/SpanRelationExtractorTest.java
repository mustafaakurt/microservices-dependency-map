package com.depmap.adapter.trace;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;

/** Span listesinden ham ilişki çıkarımı; el yapımı span'lerle, Tempo'suz. */
class SpanRelationExtractorTest {

    private static final long MS = 1_000_000L;
    private static final long T0 = 1_796_670_000_000_000_000L;

    private final List<TraceSpan> spans = new ArrayList<>();
    private int seq;

    @Test
    void clientToServerAcrossServicesIsCallAndEndpointFromHttpRoute() {
        TraceSpan client = client("t1", null, "channel-api", "transfer", 200, 0, 40);
        server("t1", client, "transfer", "POST", "/transfers", "/transfers", 200, 5, 35);

        List<RawRelation> result = SpanRelationExtractor.extract(spans);

        RawRelation calls = find(result, RelationType.CALLS, "channel-api", "transfer").orElseThrow();
        assertThat(calls.source()).isEqualTo(Source.TRACE);
        assertThat(calls.from()).isEqualTo(NodeRef.service("channel-api"));
        assertThat(calls.to()).isEqualTo(NodeRef.service("transfer"));
        RawRelation endpoint = find(result, RelationType.CALLS_ENDPOINT, "channel-api", "transfer POST /transfers")
                .orElseThrow();
        assertThat(endpoint.to()).isEqualTo(NodeRef.endpoint("transfer POST /transfers"));
        assertThat(result).hasSize(2);
    }

    @Test
    void endpointUsesRouteTemplateNotConcretePath() {
        TraceSpan client = client("t1", null, "fraud", "customer", 200, 0, 10);
        server("t1", client, "customer", "GET", "/customers/{id}/status", "/customers/C2/status", 200, 1, 9);

        List<RawRelation> result = SpanRelationExtractor.extract(spans);

        assertThat(names(result, RelationType.CALLS_ENDPOINT)).containsExactly("customer GET /customers/{id}/status");
    }

    @Test
    void serverWithoutRouteGivesCallButNoEndpoint() {
        TraceSpan client = client("t1", null, "transfer", "account", 200, 0, 10);
        server("t1", client, "account", "GET", null, "/accounts/A1", 200, 1, 9);

        List<RawRelation> result = SpanRelationExtractor.extract(spans);

        assertThat(find(result, RelationType.CALLS, "transfer", "account")).isPresent();
        assertThat(names(result, RelationType.CALLS_ENDPOINT)).isEmpty();
    }

    @Test
    void callWithinSameServiceIsIgnored() {
        TraceSpan client = client("t1", null, "account", "account", 200, 0, 10);
        server("t1", client, "account", "GET", "/accounts/{id}", "/accounts/A1", 200, 1, 9);

        assertThat(SpanRelationExtractor.extract(spans)).isEmpty();
    }

    @Test
    void clientWithoutServerToUnknownHostGivesNoRelation() {
        // core-banking enstrümante değil: trace onu göremez, ilişki yalnızca MANUAL'den gelir.
        client("t1", null, "ledger", "core-banking", null, 0, 10);

        assertThat(SpanRelationExtractor.extract(spans)).isEmpty();
    }

    @Test
    void producerAndConsumerReadFromSpanKindAndDestinationName() {
        TraceSpan producer = messaging("t1", null, "transfer", TraceSpan.Kind.PRODUCER, "transfer.completed", "publish",
                false, 0, 2);
        messaging("t1", producer, "ledger", TraceSpan.Kind.CONSUMER, "transfer.completed", "process", false, 5, 9);

        List<RawRelation> result = SpanRelationExtractor.extract(spans);

        RawRelation pub = find(result, RelationType.PUBLISHES, "transfer", "kafka:transfer.completed").orElseThrow();
        assertThat(pub.to()).isEqualTo(NodeRef.topic("kafka:transfer.completed"));
        RawRelation con = find(result, RelationType.CONSUMES, "ledger", "kafka:transfer.completed").orElseThrow();
        assertThat(con.from()).isEqualTo(NodeRef.service("ledger"));
        assertThat(result).hasSize(2);
    }

    @Test
    void messagingSpanWithoutDestinationIsIgnored() {
        messaging("t1", null, "transfer", TraceSpan.Kind.PRODUCER, null, "publish", false, 0, 2);

        assertThat(SpanRelationExtractor.extract(spans)).isEmpty();
    }

    @Test
    void receiveAndProcessOfSameMessageCountOnce() {
        TraceSpan receive = messaging("t1", null, "ledger", TraceSpan.Kind.CONSUMER, "transfer.completed", "receive",
                false, 0, 1);
        messaging("t1", receive, "ledger", TraceSpan.Kind.CONSUMER, "transfer.completed", "process", false, 1, 3);

        RawRelation con = find(SpanRelationExtractor.extract(spans), RelationType.CONSUMES, "ledger",
                "kafka:transfer.completed").orElseThrow();

        assertThat(con.metrics().callCount()).isEqualTo(1L);
    }

    @Test
    void callCountAndObservedAtAggregateAcrossTraces() {
        for (int i = 0; i < 3; i++) {
            TraceSpan c = client("t" + i, null, "channel-api", "customer", 200, i * 100L, i * 100L + 10);
            server("t" + i, c, "customer", "GET", "/customers/{id}", "/customers/C1", 200, i * 100L + 1, i * 100L + 9);
        }

        RawRelation calls = find(SpanRelationExtractor.extract(spans), RelationType.CALLS, "channel-api", "customer")
                .orElseThrow();

        assertThat(calls.metrics().callCount()).isEqualTo(3L);
        // En son gözlem: son client span'inin bitişi.
        assertThat(calls.observedAt()).isEqualTo(instant(210));
    }

    @Test
    void errorRateCounts5xxAndMissingStatusButNot4xx() {
        TraceSpan ok = client("t1", null, "transfer", "fraud", 200, 0, 10);
        server("t1", ok, "fraud", "POST", "/fraud/check", "/fraud/check", 200, 1, 9);
        TraceSpan rejected = client("t2", null, "transfer", "fraud", 422, 0, 10);
        server("t2", rejected, "fraud", "POST", "/fraud/check", "/fraud/check", 422, 1, 9);
        TraceSpan failed = client("t3", null, "transfer", "fraud", 503, 0, 10);
        server("t3", failed, "fraud", "POST", "/fraud/check", "/fraud/check", 503, 1, 9);
        // Bağlantı hatası: yanıt kodu yok, karşı tarafta server span'i yok. Hedef, aynı adresin başka
        // trace'lerdeki eşleşmesinden (server.address=fraud -> fraud) öğrenilir.
        client("t4", null, "transfer", "fraud", null, 0, 10);

        List<RawRelation> result = SpanRelationExtractor.extract(spans);

        RawRelation calls = find(result, RelationType.CALLS, "transfer", "fraud").orElseThrow();
        assertThat(calls.metrics().callCount()).isEqualTo(4L);
        assertThat(calls.metrics().errorRate()).isEqualTo(0.5);
        // Endpoint ancak server span'i varsa bilinir: bağlantı hatası endpoint kenarına girmez.
        RawRelation endpoint = find(result, RelationType.CALLS_ENDPOINT, "transfer", "fraud POST /fraud/check")
                .orElseThrow();
        assertThat(endpoint.metrics().callCount()).isEqualTo(3L);
        assertThat(endpoint.metrics().errorRate()).isEqualTo(1.0 / 3.0);
    }

    @Test
    void messagingErrorRateUsesSpanStatus() {
        messaging("t1", null, "ledger", TraceSpan.Kind.PRODUCER, "ledger.posted", "publish", true, 0, 1);
        messaging("t2", null, "ledger", TraceSpan.Kind.PRODUCER, "ledger.posted", "publish", false, 0, 1);

        RawRelation pub = find(SpanRelationExtractor.extract(spans), RelationType.PUBLISHES, "ledger",
                "kafka:ledger.posted").orElseThrow();

        assertThat(pub.metrics().callCount()).isEqualTo(2L);
        assertThat(pub.metrics().errorRate()).isEqualTo(0.5);
    }

    @Test
    void p95IsNearestRankOfCallerSpanDurations() {
        for (int i = 1; i <= 20; i++) {
            TraceSpan c = client("t" + i, null, "channel-api", "account", 200, 0, i);
            server("t" + i, c, "account", "GET", "/accounts/{id}/balance", "/accounts/A1/balance", 200, 0, 1);
        }

        RawRelation calls = find(SpanRelationExtractor.extract(spans), RelationType.CALLS, "channel-api", "account")
                .orElseThrow();

        // 20 değerde en yakın sıra: ceil(0.95 * 20) = 19. değer.
        assertThat(calls.metrics().p95Millis()).isEqualTo(19.0);
    }

    // --- yardımcılar ---

    private TraceSpan client(String trace, TraceSpan parent, String service, String host, Integer status,
            long startMs, long endMs) {
        Map<String, String> attrs = new HashMap<>();
        attrs.put("http.request.method", "GET");
        attrs.put("server.address", host);
        if (status != null) {
            attrs.put("http.response.status_code", status.toString());
        }
        return add(trace, parent, service, TraceSpan.Kind.CLIENT, status == null, startMs, endMs, attrs);
    }

    private TraceSpan server(String trace, TraceSpan parent, String service, String method, String route, String path,
            int status, long startMs, long endMs) {
        Map<String, String> attrs = new HashMap<>();
        attrs.put("http.request.method", method);
        attrs.put("url.path", path);
        attrs.put("http.response.status_code", Integer.toString(status));
        if (route != null) {
            attrs.put("http.route", route);
        }
        return add(trace, parent, service, TraceSpan.Kind.SERVER, status >= 500, startMs, endMs, attrs);
    }

    private TraceSpan messaging(String trace, TraceSpan parent, String service, TraceSpan.Kind kind, String topic,
            String operation, boolean error, long startMs, long endMs) {
        Map<String, String> attrs = new HashMap<>();
        attrs.put("messaging.system", "kafka");
        attrs.put("messaging.operation", operation);
        if (topic != null) {
            attrs.put("messaging.destination.name", topic);
        }
        return add(trace, parent, service, kind, error, startMs, endMs, attrs);
    }

    private TraceSpan add(String trace, TraceSpan parent, String service, TraceSpan.Kind kind, boolean error,
            long startMs, long endMs, Map<String, String> attrs) {
        TraceSpan span = new TraceSpan(trace, "s" + (++seq), parent == null ? null : parent.spanId(), service, kind,
                T0 + startMs * MS, T0 + endMs * MS, error, attrs);
        spans.add(span);
        return span;
    }

    private static Instant instant(long ms) {
        long nanos = T0 + ms * MS;
        return Instant.ofEpochSecond(nanos / 1_000_000_000L, nanos % 1_000_000_000L);
    }

    private static Optional<RawRelation> find(List<RawRelation> result, RelationType type, String from, String to) {
        return result.stream()
                .filter(r -> r.type() == type && r.from().name().equals(from) && r.to().name().equals(to))
                .findFirst();
    }

    private static List<String> names(List<RawRelation> result, RelationType type) {
        return result.stream().filter(r -> r.type() == type).map(r -> r.to().name()).toList();
    }
}
