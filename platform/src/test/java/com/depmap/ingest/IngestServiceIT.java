package com.depmap.ingest;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.adapter.manual.ManualAdapter;
import com.depmap.adapter.trace.TempoClient;
import com.depmap.adapter.trace.TraceAdapter;
import com.depmap.graph.GraphCounts;
import com.depmap.graph.GraphWriter;
import com.depmap.graph.ServiceMeta;
import com.depmap.merge.ConfidenceRules;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.MergeEngine;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.TempoFixtures;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.data.neo4j.core.transaction.Neo4jTransactionManager;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Gerçek config/ dosyaları ve kayıtlı Tempo yanıtlarıyla (C3 fixture'ı "load") tam tur. Docker gerektirir.
 * Beklenen değerler ground-truth.yaml'dan türetilir; #9 yalnızca STATIC olduğundan C6 öncesi beklenmez.
 */
@Testcontainers
@SuppressWarnings("unchecked")
class IngestServiceIT {

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    private static final Instant NOW = Instant.parse("2026-12-07T19:20:00Z");
    private static final ConfidenceRules DOC_RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, 7);
    private static final Path CONFIG = Path.of("..", "config");
    private static final Duration LOOKBACK = Duration.ofMinutes(15);

    private static Driver driver;
    private static Neo4jClient client;

    private final List<IngestService> services = new ArrayList<>();
    private List<ServiceInfo> catalog;
    private ManualAdapter manual;

    @BeforeAll
    static void connect() {
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
        client = Neo4jClient.create(driver);
    }

    @AfterAll
    static void disconnect() {
        driver.close();
    }

    @BeforeEach
    void emptyGraph() {
        client.query("MATCH (n) DETACH DELETE n").run();
        catalog = new CatalogAdapter(CONFIG.resolve("services.yaml")).services();
        manual = new ManualAdapter(CONFIG.resolve("dependencies.yaml"), catalog, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @AfterEach
    void closeServices() {
        services.forEach(IngestService::close);
    }

    @Test
    void firstRoundWritesGroundTruthExceptStaticOnlyRelations() {
        IngestService ingest = ingest(traceAdapter(), manual);

        ingest.runNow();

        IngestStatus status = ingest.status();
        assertThat(status.state()).isEqualTo(IngestState.IDLE);
        assertThat(status.graphReady()).isTrue();
        assertThat(status.sources()).containsEntry(Source.TRACE, SourceState.OK)
                .containsEntry(Source.MANUAL, SourceState.OK);
        assertThat(status.counts()).isEqualTo(expectedCounts());
        assertThat(count("MATCH (s:Service) RETURN count(s)")).isEqualTo(expectedCounts().services());

        for (GroundTruth.Relation r : expectedRelations()) {
            assertThat(relationExists(r)).as("ground truth #%d %s -%s-> %s", r.id(), r.from(), r.type(), r.to())
                    .isTrue();
        }

        GroundTruth.Relation manualOnly = GroundTruth.relations().stream()
                .filter(r -> r.expectedSources().equals(List.of("MANUAL"))).findFirst().orElseThrow();
        Map<String, Object> manualEdge = callEdge(manualOnly.from(), manualOnly.to());
        assertThat((List<Object>) manualEdge.get("sources")).containsExactly("MANUAL");
        assertThat(manualEdge.get("confidence")).isEqualTo((long) DOC_RULES.manualScore());

        for (List<String> pair : kafkaDependencies()) {
            assertThat(count("MATCH (:Service {name: $from})-[d:DEPENDS_ON]->(:Service {name: $to}) RETURN count(d)",
                    pair.get(0), pair.get(1))).as("DEPENDS_ON %s -> %s", pair.get(0), pair.get(1)).isEqualTo(1L);
        }
    }

    @Test
    void twoRoundsWithSameDataKeepCounts() {
        IngestService ingest = ingest(traceAdapter(), manual);

        ingest.runNow();
        Map<String, Long> nodes = nodeCounts();
        Map<String, Long> edges = edgeCounts();
        GraphCounts counts = ingest.status().counts();
        ingest.runNow();

        assertThat(nodeCounts()).isEqualTo(nodes);
        assertThat(edgeCounts()).isEqualTo(edges).containsKey("DEPENDS_ON");
        assertThat(ingest.status().counts()).isEqualTo(counts);
    }

    @Test
    void partialRoundWithFailingTraceKeepsGraphAndConfidence() {
        GroundTruth.Relation first = GroundTruth.relations().stream().filter(r -> r.id() == 1).findFirst()
                .orElseThrow();
        ingest(traceAdapter(), manual).runNow();
        Map<String, Long> nodes = nodeCounts();
        Map<String, Long> edges = edgeCounts();
        Map<String, Object> before = callEdge(first.from(), first.to());

        IngestService partial = ingest(new FailingTrace(), manual);
        partial.runNow();

        assertThat(nodeCounts()).isEqualTo(nodes);
        assertThat(edgeCounts()).isEqualTo(edges);
        Map<String, Object> after = callEdge(first.from(), first.to());
        assertThat(after.get("confidence")).isEqualTo(before.get("confidence"));
        assertThat(after.get("edgeClass")).isEqualTo(before.get("edgeClass"));
        IngestStatus status = partial.status();
        assertThat(status.sources()).containsEntry(Source.TRACE, SourceState.FAILED)
                .containsEntry(Source.MANUAL, SourceState.OK);
        assertThat(status.state()).isEqualTo(IngestState.IDLE);
        assertThat(status.counts()).isEqualTo(expectedCounts());
    }

    // --- beklenenler (ground-truth.yaml'dan) ---

    private static List<GroundTruth.Relation> expectedRelations() {
        return GroundTruth.relations().stream().filter(r -> !r.expectedSources().equals(List.of("STATIC"))).toList();
    }

    private static boolean messaging(GroundTruth.Relation r) {
        return r.type() == RelationType.PUBLISHES || r.type() == RelationType.CONSUMES;
    }

    /** Kafka'da tüketici üreticiye bağımlıdır; aynı topic'in tüketicisi ve üreticisi çifti. */
    private static Set<List<String>> kafkaDependencies() {
        Set<List<String>> pairs = new LinkedHashSet<>();
        for (GroundTruth.Relation consumer : expectedRelations()) {
            if (consumer.type() != RelationType.CONSUMES) {
                continue;
            }
            for (GroundTruth.Relation producer : expectedRelations()) {
                if (producer.type() == RelationType.PUBLISHES && producer.to().equals(consumer.to())
                        && !producer.from().equals(consumer.from())) {
                    pairs.add(List.of(consumer.from(), producer.from()));
                }
            }
        }
        return pairs;
    }

    private static GraphCounts expectedCounts() {
        Set<String> serviceNames = new LinkedHashSet<>();
        Set<List<String>> dependencies = new LinkedHashSet<>(kafkaDependencies());
        for (GroundTruth.Relation r : expectedRelations()) {
            serviceNames.add(r.from());
            if (!messaging(r)) {
                serviceNames.add(r.to());
                dependencies.add(List.of(r.from(), r.to()));
            }
        }
        return new GraphCounts(serviceNames.size(), expectedRelations().size(), dependencies.size());
    }

    // --- yardımcılar ---

    private IngestService ingest(SourceAdapter... adapters) {
        List<ServiceMeta> meta = catalog.stream()
                .map(s -> new ServiceMeta(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external()))
                .toList();
        ConfidenceScorer scorer = new ConfidenceScorer(DOC_RULES);
        GraphWriter writer = new GraphWriter(client, new Neo4jTransactionManager(driver), scorer,
                new DependencyDeriver(DOC_RULES.certainThreshold()));
        IngestService service = new IngestService(List.of(adapters), new MergeEngine(scorer), writer, meta,
                manual.aliases().asMap(), LOOKBACK, Clock.fixed(NOW, ZoneOffset.UTC));
        services.add(service);
        return service;
    }

    private static TraceAdapter traceAdapter() {
        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        TempoFixtures.serve(server, "load");
        return new TraceAdapter(new TempoClient(builder.build()), LOOKBACK, 500, true, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private static boolean relationExists(GroundTruth.Relation r) {
        String target = messaging(r) ? "Topic {key: $to}" : "Service {name: $to}";
        String query = "MATCH (:Service {name: $from})-[e:" + r.type().name() + "]->(:" + target + ") RETURN count(e)";
        return count(query, r.from(), r.to()) == 1L;
    }

    private static Map<String, Object> callEdge(String from, String to) {
        return client.query("""
                        MATCH (:Service {name: $from})-[r:CALLS]->(:Service {name: $to})
                        RETURN r.sources AS sources, r.confidence AS confidence, r.edgeClass AS edgeClass""")
                .bind(from).to("from").bind(to).to("to").fetch().one().orElseThrow();
    }

    private static long count(String query) {
        return client.query(query).fetchAs(Long.class).one().orElseThrow();
    }

    private static long count(String query, String from, String to) {
        return client.query(query).bind(from).to("from").bind(to).to("to").fetchAs(Long.class).one().orElseThrow();
    }

    private static Map<String, Long> nodeCounts() {
        Map<String, Long> counts = new TreeMap<>();
        client.query("MATCH (n) UNWIND labels(n) AS label RETURN label, count(*) AS c").fetch().all()
                .forEach(r -> counts.put((String) r.get("label"), (Long) r.get("c")));
        return counts;
    }

    private static Map<String, Long> edgeCounts() {
        Map<String, Long> counts = new TreeMap<>();
        client.query("MATCH ()-[r]->() RETURN type(r) AS t, count(*) AS c").fetch().all()
                .forEach(r -> counts.put((String) r.get("t"), (Long) r.get("c")));
        return counts;
    }

    /** Tempo erişilemiyormuş gibi davranan TRACE kaynağı. */
    private static final class FailingTrace implements SourceAdapter {

        @Override
        public Source source() {
            return Source.TRACE;
        }

        @Override
        public List<RawRelation> collect() {
            throw new IllegalStateException("Tempo erişilemedi (test)");
        }
    }
}
