package com.depmap.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.adapter.manual.ManualAdapter;
import com.depmap.adapter.staticscan.ServiceScanner;
import com.depmap.adapter.staticscan.StaticAdapter;
import com.depmap.adapter.trace.TempoClient;
import com.depmap.adapter.trace.TraceAdapter;
import com.depmap.graph.GraphReader;
import com.depmap.graph.GraphWriter;
import com.depmap.graph.ServiceMeta;
import com.depmap.merge.MergeEngine;
import com.depmap.merge.MergeResult;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.JsonShape;
import com.depmap.testsupport.TestbedServices;
import com.fasterxml.jackson.core.util.DefaultIndenter;
import com.fasterxml.jackson.core.util.DefaultPrettyPrinter;
import com.fasterxml.jackson.core.util.Separators;
import com.depmap.testsupport.TempoFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectWriter;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Uçtan uca: test ortamı verisi (kayıtlı Tempo yanıtları ve config/ YAML'ları) gerçek GraphWriter ile
 * Neo4j'ye yazılır, uçlar gerçek GraphReader üzerinden okur. Docker gerektirir.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ApiIT {

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    private static final Instant NOW = Instant.parse("2026-12-07T19:20:00Z");
    private static final Path CONFIG = Path.of("..", "config").toAbsolutePath().normalize();
    private static final ObjectMapper MAPPER = new ObjectMapper();
    // Sözleşme bölüm 1: ISO 8601 UTC, saniye hassasiyeti (örn. 2026-12-03T20:10:00Z).
    private static final String SECONDS_UTC = "\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z";
    // İki boşluk girinti, LF ve "alan": değer biçimi; dosyalar elle okunabilsin.
    private static final ObjectWriter PRETTY = MAPPER.writer(new DefaultPrettyPrinter()
            .withObjectIndenter(new DefaultIndenter("  ", "\n"))
            .withArrayIndenter(new DefaultIndenter("  ", "\n"))
            .withSeparators(Separators.createDefaultInstance()
                    .withObjectFieldValueSpacing(Separators.Spacing.AFTER)));

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("NEO4J_URI", NEO4J::getBoltUrl);
        registry.add("NEO4J_PASSWORD", NEO4J::getAdminPassword);
        registry.add("SERVICES_YAML_PATH", () -> CONFIG.resolve("services.yaml").toString());
        registry.add("DEPENDENCIES_YAML_PATH", () -> CONFIG.resolve("dependencies.yaml").toString());
        registry.add("INGEST_ENABLED", () -> "false");
        registry.add("TEMPO_URL", ApiIT::fakeTempoUrl);
        registry.add("STATIC_SCAN_ROOTS", TestbedServices::scanRootsProperty);
    }

    // Kayıtlı test ortamı yanıtlarını (tempo/load) veren sahte Tempo; istek üzerine toplama turu gerçek
    // TraceAdapter ile buradan okur.
    private static HttpServer tempo;

    private static synchronized String fakeTempoUrl() {
        if (tempo == null) {
            try {
                tempo = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            Path dir = TempoFixtures.dir("load");
            tempo.createContext("/api/search", ex -> respond(ex, dir.resolve("search.json")));
            tempo.createContext("/api/v2/traces/", ex -> respond(ex, dir.resolve("traces")
                    .resolve(ex.getRequestURI().getPath().substring("/api/v2/traces/".length()) + ".json")));
            tempo.start();
        }
        return "http://127.0.0.1:" + tempo.getAddress().getPort();
    }

    private static void respond(HttpExchange ex, Path file) throws IOException {
        byte[] body = Files.exists(file) ? Files.readAllBytes(file) : "{}".getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(Files.exists(file) ? 200 : 404, body.length);
        try (OutputStream out = ex.getResponseBody()) {
            out.write(body);
        }
    }

    @AfterAll
    static void stopTempo() {
        if (tempo != null) {
            tempo.stop(0);
        }
    }

    @Autowired
    TestRestTemplate http;

    @Autowired
    Neo4jClient client;

    @Autowired
    GraphWriter writer;

    @Autowired
    MergeEngine mergeEngine;

    @Autowired
    GraphReader reader;

    @BeforeEach
    void emptyGraph() {
        client.query("MATCH (n) DETACH DELETE n").run();
    }

    @Test
    void accountImpactHasSixCertainServicesFromGroundTruth() throws Exception {
        writeTestEnvironment();

        ResponseEntity<String> response = http.getForEntity("/api/v1/impact?service=account", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = MAPPER.readTree(response.getBody());
        assertThat(body.at("/summary/certainCount").asInt()).isEqualTo(6);
        List<GroundTruth.Impacted> actual = new ArrayList<>();
        body.get("impacted").forEach(i -> {
            assertThat(i.get("class").asText()).isEqualTo("KESIN");
            actual.add(new GroundTruth.Impacted(i.get("service").asText(), i.get("distance").asInt()));
        });
        assertThat(actual).containsExactlyInAnyOrderElementsOf(GroundTruth.impactOf("account"));
    }

    @Test
    void serviceDetailHasTraceMetricsAndGraphOwnership() throws Exception {
        writeTestEnvironment();

        ResponseEntity<String> response = http.getForEntity("/api/v1/services/account", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode body = MAPPER.readTree(response.getBody());
        assertThat(body.get("tier").asInt()).isEqualTo(1);
        assertThat(body.get("external").asBoolean()).isFalse();
        assertThat(body.at("/metrics/callCount").asLong()).isPositive();
        assertThat(body.at("/dependsOn/0/class").asText()).isEqualTo("KESIN");
    }

    /**
     * Örneklerin verisi D3 ile aynıdır: RiskScorerTest'in ölçülmüş çağrı hacmi tablosu bu graftan çıkar.
     * Servise gelen CALLS callCount toplamı, Kafka hariç.
     */
    @Test
    void weekTwoMeasurementGivesD3CallVolumes() {
        writeWeekTwoMeasurement();

        assertThat(reader.callVolumes()).containsEntry("account", 499L).containsEntry("customer", 747L)
                .containsEntry("transfer", 249L).containsEntry("fraud", 248L)
                .containsEntry("channel-api", 0L).containsEntry("ledger", 0L).containsEntry("notification", 0L)
                .containsEntry("core-banking", 0L);
    }

    @Test
    void graphEdgesPointFromDependentToDependencyWithCallsMetrics() throws Exception {
        writeWeekTwoMeasurement();

        JsonNode body = json("/api/v1/graph");

        assertThat(body.get("nodes")).hasSize(8);
        assertThat(body.get("edges")).hasSize(12);
        JsonNode calls = ImpactApiTest.find(body.get("edges"), "id", "channel-api->account");
        assertThat(calls.get("source").asText()).isEqualTo("channel-api");
        assertThat(calls.get("target").asText()).isEqualTo("account");
        assertThat(calls.get("callCount").asLong()).isEqualTo(122);
        assertThat(calls.get("lastSeen").asText()).isEqualTo("2026-12-07T19:20:00Z");
        JsonNode kafka = ImpactApiTest.find(body.get("edges"), "id", "ledger->transfer");
        assertThat(kafka.get("type").asText()).isEqualTo("CONSUMES");
        assertThat(kafka.get("via")).extracting(JsonNode::asText).containsExactly("kafka:transfer.completed");
        for (String field : List.of("callCount", "errorRate", "p95Ms", "lastSeen")) {
            assertThat(kafka.get(field).isNull()).as(field).isTrue();
        }
        JsonNode hidden = ImpactApiTest.find(body.get("edges"), "id", "transfer->notification");
        assertThat(hidden.get("sources")).extracting(JsonNode::asText).containsExactly("STATIC");
        assertThat(hidden.get("confidence").asInt()).isEqualTo(3);
        assertThat(hidden.get("class").asText()).isEqualTo("POTANSIYEL");
        assertThat(hidden.get("callCount").isNull()).isTrue();
        assertThat(hidden.get("lastSeen").isNull()).isTrue();
    }

    /**
     * STATIC kaynağı #1-#13'e eklenince güven 8'den 9'a çıkar ama sınıf zaten KESIN'di; E, F ve B yalnızca
     * kesin/potansiyel ayrımına baktığı için risk skorları değişmez. Beklenen skorlar C6 öncesi
     * docs/api-examples/criticality.json'daki değerlerdir.
     */
    @Test
    void staticSourceRaisesConfidenceButKeepsRiskScores() throws Exception {
        writeWeekTwoMeasurement();

        assertThat(writer.counts().edges()).isEqualTo(groundTruthEdgeCount());
        assertThat(writer.counts().dependsOn()).isEqualTo(groundTruthDependsOnCount());
        JsonNode edges = json("/api/v1/graph").get("edges");
        for (JsonNode edge : edges) {
            List<String> sources = new ArrayList<>();
            edge.get("sources").forEach(n -> sources.add(n.asText()));
            if (sources.contains("TRACE")) {
                assertThat(sources).as(edge.get("id").asText()).containsExactlyInAnyOrder("TRACE", "STATIC");
                assertThat(edge.get("confidence").asInt()).as(edge.get("id").asText()).isEqualTo(9);
            }
        }
        Map<String, Double> scores = new HashMap<>();
        json("/api/v1/criticality").forEach(r -> scores.put(r.get("service").asText(), r.get("riskScore").asDouble()));
        assertThat(scores).containsEntry("account", 71.3).containsEntry("customer", 63.6)
                .containsEntry("transfer", 62.6);
    }

    /** Ground truth'taki ilişki sayısı (CALLS, PUBLISHES, CONSUMES). */
    private static long groundTruthEdgeCount() {
        return GroundTruth.relations().size();
    }

    /** Her CALLS bir DEPENDS_ON; her CONSUMES, topic'in tek üreticisine bir DEPENDS_ON. */
    private static long groundTruthDependsOnCount() {
        return GroundTruth.relations().stream()
                .filter(r -> r.type() == RelationType.CALLS || r.type() == RelationType.CONSUMES).count();
    }

    @Test
    void minConfidenceHidesPotentialEdge() throws Exception {
        writeWeekTwoMeasurement();

        JsonNode edges = json("/api/v1/graph?minConfidence=7").get("edges");

        assertThat(edges).hasSize(11);
        assertThat(edges).noneSatisfy(e -> assertThat(e.get("id").asText()).isEqualTo("transfer->notification"));
    }

    @Test
    void criticalityIsSortedDescendingWithAccountFirst() throws Exception {
        writeWeekTwoMeasurement();

        JsonNode rows = json("/api/v1/criticality");

        assertThat(rows).hasSize(8);
        assertThat(rows.get(0).get("service").asText()).isEqualTo("account");
        for (int i = 1; i < rows.size(); i++) {
            assertThat(rows.get(i).get("riskScore").asDouble())
                    .isLessThanOrEqualTo(rows.get(i - 1).get("riskScore").asDouble());
        }
        assertThat(ImpactApiTest.find(rows, "core-banking").get("external").asBoolean()).isTrue();
    }

    @Test
    void cyclesIsEmptyListWithoutCycle() throws Exception {
        write(new ArrayList<>(List.of(trace(RelationType.CALLS, "channel-api", NodeRef.service("account"), 10))));

        JsonNode cycles = json("/api/v1/cycles");

        assertThat(cycles.isArray()).isTrue();
        assertThat(cycles).isEmpty();
    }

    @Test
    void serviceWithoutEdgesHasTierOnlyRiskScore() throws Exception {
        writeWeekTwoMeasurement(List.of(new ServiceMeta("isolated", "Yalnız Ekip", "Yalnız", "#yalniz", 1, false)));

        JsonNode row = ImpactApiTest.find(json("/api/v1/criticality"), "isolated");

        // Analiz Kuralları bölüm 5: E, F, B, V sıfır; tier 1 = 1,0 × 25.
        assertThat(row.get("riskScore").asDouble()).isEqualTo(25.0);
        assertThat(ImpactApiTest.find(json("/api/v1/services"), "name", "isolated").get("riskScore").asDouble())
                .isEqualTo(25.0);
    }

    @Test
    void configReturnsApplicationDefaults() throws Exception {
        JsonNode config = json("/api/v1/config");

        assertThat(config.at("/analysis/maxDepth").asInt()).isEqualTo(10);
        assertThat(config.at("/analysis/certainThreshold").asInt()).isEqualTo(7);
        assertThat(config.at("/risk/weights/impact").asInt()).isEqualTo(35);
        assertThat(config.at("/catalog/defaultTier").asInt()).isEqualTo(2);
    }

    /**
     * docs/api-examples altındaki örnekler elle yazılmaz: hafta 2 ölçümüyle (D3 ile aynı veri) kurulan
     * grafta gerçek uçların cevabıdır (generatedAt hariç). Yeniden üretmek için:
     * mvn verify -Dit.test=ApiIT -Ddepmap.examples.write=true
     */
    @Test
    void examplesAreRealResponsesForWeekTwoMeasurement() throws Exception {
        writeWeekTwoMeasurement();
        boolean write = Boolean.getBoolean("depmap.examples.write");

        for (String[] example : new String[][] {
                {"impact.json", "/api/v1/impact?service=account"},
                {"services.json", "/api/v1/services"},
                {"service-detail.json", "/api/v1/services/account"},
                {"graph.json", "/api/v1/graph"},
                {"criticality.json", "/api/v1/criticality"},
                {"cycles.json", "/api/v1/cycles"},
                {"teams.json", "/api/v1/teams"},
                {"config.json", "/api/v1/config"}}) {
            ResponseEntity<String> response = http.getForEntity(example[1], String.class);
            assertThat(response.getStatusCode()).as(example[1]).isEqualTo(HttpStatus.OK);
            JsonNode actual = MAPPER.readTree(response.getBody());
            Path file = JsonShape.EXAMPLES.resolve(example[0]);
            if (write) {
                Files.writeString(file, PRETTY.writeValueAsString(actual) + "\n");
            } else {
                assertThat(withoutGeneratedAt(actual)).as(example[0])
                        .isEqualTo(withoutGeneratedAt(JsonShape.example(example[0])));
            }
        }
    }

    /**
     * ingest-status-initial.json uygulama kalktığında, ingest-status.json istek üzerine başlatılan ilk turdan
     * sonraki gerçek cevaptır (kaynaklar: sahte Tempo ve config/ YAML'ları). Zamana bağlı lastRunAt ve
     * lastRunDurationMs karşılaştırılmaz. Yeniden üretmek için examplesAreRealResponsesForWeekTwoMeasurement'a
     * bakın; aynı bayrak bu dosyaları da yazar.
     */
    @Test
    void ingestStatusExamplesAreRealResponses() throws Exception {
        boolean write = Boolean.getBoolean("depmap.examples.write");

        JsonNode initial = json("/api/v1/ingest/status");
        assertThat(initial.get("graphReady").asBoolean()).as("bu sınıfta daha önce tur çalışmamalı").isFalse();
        assertThat(initial.get("lastRunAt").isNull()).isTrue();
        assertThat(initial.get("lastRunDurationMs").isNull()).isTrue();
        assertThat(initial.get("counts").isNull()).isTrue();
        writeOrCompare(write, "ingest-status-initial.json", initial);

        ResponseEntity<String> refresh = http.postForEntity("/api/v1/ingest/refresh", null, String.class);
        assertThat(refresh.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        JsonNode done = awaitRoundEnd();

        assertThat(done.get("state").asText()).isEqualTo("IDLE");
        assertThat(done.get("graphReady").asBoolean()).isTrue();
        assertThat(done.get("sources").get("TRACE").asText()).isEqualTo("OK");
        assertThat(done.get("sources").get("MANUAL").asText()).isEqualTo("OK");
        assertThat(done.get("sources").get("STATIC").asText()).isEqualTo("OK");
        assertThat(done.get("counts").get("edges").asLong()).isEqualTo(groundTruthEdgeCount());
        assertThat(done.get("counts").get("dependsOn").asLong()).isEqualTo(groundTruthDependsOnCount());
        assertThat(done.get("counts").get("services").asLong()).isPositive();
        assertThat(Instant.parse(done.get("lastRunAt").asText())).isNotNull();
        assertThat(done.get("lastRunAt").asText()).matches(SECONDS_UTC);
        // Kayıtlı Tempo yanıtlarındaki span zamanları nanosaniyelidir; API saniyeye kırpar (E4).
        List<String> lastSeen = new ArrayList<>();
        json("/api/v1/graph").get("edges").forEach(e -> {
            if (!e.get("lastSeen").isNull()) {
                lastSeen.add(e.get("lastSeen").asText());
            }
        });
        assertThat(lastSeen).isNotEmpty().allMatch(t -> t.matches(SECONDS_UTC));
        ObjectNode stable = done.deepCopy();
        stable.remove(List.of("lastRunAt", "lastRunDurationMs"));
        if (write) {
            writeOrCompare(true, "ingest-status.json", done);
        } else {
            ObjectNode expected = JsonShape.example("ingest-status.json").deepCopy();
            expected.remove(List.of("lastRunAt", "lastRunDurationMs"));
            assertThat(stable).as("ingest-status.json").isEqualTo(expected);
        }
    }

    private JsonNode awaitRoundEnd() throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        JsonNode status = json("/api/v1/ingest/status");
        while ("RUNNING".equals(status.get("state").asText()) && System.nanoTime() < deadline) {
            Thread.sleep(100);
            status = json("/api/v1/ingest/status");
        }
        assertThat(status.get("state").asText()).as("tur 60 sn içinde bitmeli").isNotEqualTo("RUNNING");
        return status;
    }

    private static void writeOrCompare(boolean write, String file, JsonNode actual) throws IOException {
        if (write) {
            Files.writeString(JsonShape.EXAMPLES.resolve(file), PRETTY.writeValueAsString(actual) + "\n");
        } else {
            assertThat(actual).as(file).isEqualTo(JsonShape.example(file));
        }
    }

    /**
     * Hata örnekleri de gerçek cevaptır (sözleşme bölüm 1 ve 6): boş grafta 503, hafta 2 ölçümünde bilinmeyen
     * servis 404 ve aralık dışı derinlik 400. Aynı bayrakla yeniden üretilir.
     */
    @Test
    void errorExamplesAreRealResponses() throws Exception {
        boolean write = Boolean.getBoolean("depmap.examples.write");

        writeOrCompare(write, "error-graph-not-ready.json",
                error("/api/v1/impact?service=account", HttpStatus.SERVICE_UNAVAILABLE));

        writeWeekTwoMeasurement();
        writeOrCompare(write, "error.json", error("/api/v1/impact?service=acount", HttpStatus.NOT_FOUND));
        writeOrCompare(write, "error-invalid-parameter.json",
                error("/api/v1/impact?service=account&depth=99", HttpStatus.BAD_REQUEST));
    }

    private JsonNode error(String path, HttpStatus expected) throws IOException {
        ResponseEntity<String> response = http.getForEntity(path, String.class);
        assertThat(response.getStatusCode()).as(path).isEqualTo(expected);
        return MAPPER.readTree(response.getBody());
    }

    @Test
    void emptyGraphIs503() {
        ResponseEntity<String> response = http.getForEntity("/api/v1/impact?service=account", String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).contains("\"code\":\"GRAPH_NOT_READY\"");
    }

    private static JsonNode withoutGeneratedAt(JsonNode node) {
        JsonNode copy = node.deepCopy();
        if (copy.isObject()) {
            ((ObjectNode) copy).remove("generatedAt");
        }
        return copy;
    }

    /**
     * docs/reports/hafta2-kontrol.md, "DEPENDS_ON kenarları ve ground truth", tur 1: kenar başına bir TRACE
     * gözlemi, callCount tablodaki değer. Raporda errorRate ve p95 ölçülmedi; null verilir. MANUAL kenarlar
     * config/dependencies.yaml'dan. Güven ve DEPENDS_ON gerçek MergeEngine ve GraphWriter ile hesaplanır.
     */
    private void writeWeekTwoMeasurement() {
        writeWeekTwoMeasurement(List.of());
    }

    private void writeWeekTwoMeasurement(List<ServiceMeta> extraServices) {
        List<RawRelation> records = new ArrayList<>(List.of(
                trace(RelationType.CALLS, "channel-api", NodeRef.service("customer"), 129),
                trace(RelationType.CALLS, "channel-api", NodeRef.service("account"), 122),
                trace(RelationType.CALLS, "channel-api", NodeRef.service("transfer"), 249),
                trace(RelationType.CALLS, "transfer", NodeRef.service("account"), 248),
                trace(RelationType.CALLS, "transfer", NodeRef.service("fraud"), 248),
                trace(RelationType.CALLS, "fraud", NodeRef.service("customer"), 248),
                trace(RelationType.CALLS, "account", NodeRef.service("customer"), 370),
                trace(RelationType.CALLS, "customer", NodeRef.service("account"), 129),
                trace(RelationType.PUBLISHES, "transfer", NodeRef.topic("kafka:transfer.completed"), 248),
                trace(RelationType.CONSUMES, "ledger", NodeRef.topic("kafka:transfer.completed"), 246),
                trace(RelationType.PUBLISHES, "ledger", NodeRef.topic("kafka:ledger.posted"), 246),
                trace(RelationType.CONSUMES, "notification", NodeRef.topic("kafka:ledger.posted"), 247)));
        // STATIC kayıtları elle yazılmaz: gerçek StaticAdapter test ortamının servis klasörlerini tarar (#9 dahil).
        records.addAll(new StaticAdapter(TestbedServices.roots(), new ServiceScanner(ServiceScanner.defaultDetectors()),
                Clock.fixed(NOW, ZoneOffset.UTC)).collect());
        write(records, extraServices);
    }

    private static RawRelation trace(RelationType type, String from, NodeRef to, long callCount) {
        return new RawRelation(type, NodeRef.service(from), to, Source.TRACE, NOW,
                new RelationMetrics(callCount, null, null));
    }

    private void writeTestEnvironment() {
        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        TempoFixtures.serve(server, "load");
        write(new ArrayList<>(new TraceAdapter(new TempoClient(builder.build()),
                Duration.ofMinutes(15), 500, true, Clock.fixed(NOW, ZoneOffset.UTC)).collect()));
    }

    private void write(List<RawRelation> records) {
        write(records, List.of());
    }

    private void write(List<RawRelation> records, List<ServiceMeta> extraServices) {
        List<ServiceInfo> catalog = new CatalogAdapter(CONFIG.resolve("services.yaml")).services();
        ManualAdapter manual = new ManualAdapter(CONFIG.resolve("dependencies.yaml"), catalog,
                Clock.fixed(NOW, ZoneOffset.UTC));
        records.addAll(manual.collect());
        MergeResult result = mergeEngine.merge(records, manual.aliases().asMap(), NOW);
        List<ServiceMeta> services = new ArrayList<>(catalog.stream()
                .map(s -> new ServiceMeta(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external()))
                .toList());
        services.addAll(extraServices);
        writer.write(result, services, NOW);
    }

    private JsonNode json(String path) throws Exception {
        ResponseEntity<String> response = http.getForEntity(path, String.class);
        assertThat(response.getStatusCode()).as(path).isEqualTo(HttpStatus.OK);
        return MAPPER.readTree(response.getBody());
    }
}
