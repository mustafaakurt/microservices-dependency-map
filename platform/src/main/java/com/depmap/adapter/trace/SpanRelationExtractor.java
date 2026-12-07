package com.depmap.adapter.trace;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;

/**
 * Span'lerden ham ilişki çıkarır (saf fonksiyon, ağ yok).
 *
 * <ul>
 *   <li>{@code CALLS}/{@code CALLS_ENDPOINT}: A'daki CLIENT span'inin çocuğu B'deki SERVER span'i
 *       (A ≠ B). Endpoint adı SERVER span'inin metodu ve {@code http.route} şablonudur.</li>
 *   <li>Karşılığı gelmeyen CLIENT span'i (bağlantı hatası), {@code server.address} değeri başka
 *       trace'lerde tek bir servise eşleşmişse o servise yapılmış çağrı sayılır.</li>
 *   <li>{@code PUBLISHES}/{@code CONSUMES}: PRODUCER/CONSUMER span'i ve
 *       {@code messaging.destination.name}; topic adı {@code <messaging.system>:<topic>}.</li>
 * </ul>
 *
 * Metrikler: callCount gözlem sayısı; errorRate HTTP'de yanıt kodu 5xx veya hiç olmayan CLIENT
 * span oranı, mesajlaşmada durumu ERROR olan span oranı; p95 çağıranın span sürelerinden (en yakın sıra).
 */
public final class SpanRelationExtractor {

    private static final String HTTP_STATUS = "http.response.status_code";
    private static final String HTTP_METHOD = "http.request.method";
    private static final String HTTP_ROUTE = "http.route";
    private static final String SERVER_ADDRESS = "server.address";
    private static final String DESTINATION = "messaging.destination.name";
    private static final String MESSAGING_SYSTEM = "messaging.system";
    private static final String MESSAGING_OPERATION = "messaging.operation";

    private SpanRelationExtractor() {
    }

    public static List<RawRelation> extract(Collection<TraceSpan> spans) {
        Map<Key, Aggregate> edges = new LinkedHashMap<>();
        Map<String, List<TraceSpan>> byTrace = spans.stream()
                .collect(Collectors.groupingBy(TraceSpan::traceId, LinkedHashMap::new, Collectors.toList()));

        Map<String, Set<String>> hostToService = new HashMap<>();
        List<TraceSpan> unmatchedClients = new ArrayList<>();
        for (List<TraceSpan> trace : byTrace.values()) {
            extractCalls(trace, edges, hostToService, unmatchedClients);
        }
        for (TraceSpan client : unmatchedClients) {
            Set<String> targets = hostToService.get(client.attribute(SERVER_ADDRESS));
            // Belirsiz veya hiç görülmemiş adres (ör. enstrümante edilmemiş core-banking) ilişki üretmez.
            if (targets != null && targets.size() == 1) {
                String callee = targets.iterator().next();
                if (!callee.equals(client.service())) {
                    edges.computeIfAbsent(new Key(RelationType.CALLS, NodeRef.service(client.service()),
                            NodeRef.service(callee)), k -> new Aggregate()).add(client, isHttpError(client));
                }
            }
        }
        extractMessaging(spans, edges);

        return edges.entrySet().stream()
                .map(e -> e.getValue().toRelation(e.getKey()))
                .sorted(Comparator.comparing((RawRelation r) -> r.type())
                        .thenComparing(r -> r.from().name())
                        .thenComparing(r -> r.to().name()))
                .toList();
    }

    private static void extractCalls(List<TraceSpan> trace, Map<Key, Aggregate> edges,
            Map<String, Set<String>> hostToService, List<TraceSpan> unmatchedClients) {
        Map<String, TraceSpan> byId = trace.stream()
                .collect(Collectors.toMap(TraceSpan::spanId, Function.identity(), (a, b) -> a));
        Set<String> matchedClients = new HashSet<>();
        for (TraceSpan server : trace) {
            if (server.kind() != TraceSpan.Kind.SERVER || server.parentSpanId() == null) {
                continue;
            }
            TraceSpan client = byId.get(server.parentSpanId());
            if (client == null || client.kind() != TraceSpan.Kind.CLIENT) {
                continue;
            }
            matchedClients.add(client.spanId());
            if (client.service().equals(server.service())) {
                continue;
            }
            String host = client.attribute(SERVER_ADDRESS);
            if (host != null) {
                hostToService.computeIfAbsent(host, h -> new HashSet<>()).add(server.service());
            }
            boolean error = isHttpError(client);
            NodeRef caller = NodeRef.service(client.service());
            edges.computeIfAbsent(new Key(RelationType.CALLS, caller, NodeRef.service(server.service())),
                    k -> new Aggregate()).add(client, error);
            String method = server.attribute(HTTP_METHOD);
            String route = server.attribute(HTTP_ROUTE);
            if (method != null && route != null) {
                NodeRef endpoint = NodeRef.endpoint(server.service() + " " + method + " " + route);
                edges.computeIfAbsent(new Key(RelationType.CALLS_ENDPOINT, caller, endpoint),
                        k -> new Aggregate()).add(client, error);
            }
        }
        for (TraceSpan span : trace) {
            if (span.kind() == TraceSpan.Kind.CLIENT && !matchedClients.contains(span.spanId())
                    && span.attribute(SERVER_ADDRESS) != null) {
                unmatchedClients.add(span);
            }
        }
    }

    private static void extractMessaging(Collection<TraceSpan> spans, Map<Key, Aggregate> edges) {
        Map<Key, List<TraceSpan>> consumers = new LinkedHashMap<>();
        for (TraceSpan span : spans) {
            String destination = span.attribute(DESTINATION);
            if (destination == null || destination.isBlank()) {
                continue;
            }
            String system = span.attribute(MESSAGING_SYSTEM);
            NodeRef topic = NodeRef.topic(system == null || system.isBlank() ? destination : system + ":" + destination);
            NodeRef service = NodeRef.service(span.service());
            if (span.kind() == TraceSpan.Kind.PRODUCER) {
                edges.computeIfAbsent(new Key(RelationType.PUBLISHES, service, topic), k -> new Aggregate())
                        .add(span, span.statusError());
            } else if (span.kind() == TraceSpan.Kind.CONSUMER) {
                consumers.computeIfAbsent(new Key(RelationType.CONSUMES, service, topic), k -> new ArrayList<>())
                        .add(span);
            }
        }
        consumers.forEach((key, list) -> {
            // Aynı mesaj için hem receive hem process span'i çıkabilir; process varsa yalnızca o sayılır.
            List<TraceSpan> process = list.stream()
                    .filter(s -> "process".equals(s.attribute(MESSAGING_OPERATION)))
                    .toList();
            Aggregate aggregate = edges.computeIfAbsent(key, k -> new Aggregate());
            for (TraceSpan s : process.isEmpty() ? list : process) {
                aggregate.add(s, s.statusError());
            }
        });
    }

    /** İş kuralı kaynaklı 4xx (ör. fraud reddi 422) hata değildir; 5xx ve yanıtsız çağrı hatadır. */
    private static boolean isHttpError(TraceSpan client) {
        String status = client.attribute(HTTP_STATUS);
        if (status == null || status.isBlank()) {
            return true;
        }
        try {
            return Integer.parseInt(status.trim()) >= 500;
        } catch (NumberFormatException e) {
            return true;
        }
    }

    private record Key(RelationType type, NodeRef from, NodeRef to) {
    }

    private static final class Aggregate {
        private final List<Double> durations = new ArrayList<>();
        private long errors;
        private long lastEndNanos = Long.MIN_VALUE;

        void add(TraceSpan span, boolean error) {
            durations.add(span.durationMillis());
            if (error) {
                errors++;
            }
            lastEndNanos = Math.max(lastEndNanos, span.endNanos());
        }

        RawRelation toRelation(Key key) {
            long count = durations.size();
            RelationMetrics metrics = new RelationMetrics(count, (double) errors / count, p95());
            Instant observedAt = Instant.ofEpochSecond(Math.floorDiv(lastEndNanos, 1_000_000_000L),
                    Math.floorMod(lastEndNanos, 1_000_000_000L));
            return new RawRelation(key.type(), key.from(), key.to(), Source.TRACE, observedAt, metrics);
        }

        private double p95() {
            List<Double> sorted = durations.stream().sorted().toList();
            int rank = (int) Math.ceil(0.95 * sorted.size());
            return sorted.get(Math.max(rank, 1) - 1);
        }
    }
}
