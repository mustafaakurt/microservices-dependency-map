package com.depmap.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.adapter.manual.ManualAdapter;
import com.depmap.adapter.trace.TempoClient;
import com.depmap.adapter.trace.TraceAdapter;
import com.depmap.merge.ConfidenceRules;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.MergeEngine;
import com.depmap.merge.MergeResult;
import com.depmap.merge.MergedEdge;
import com.depmap.testsupport.GroundTruth;
import com.depmap.testsupport.TempoFixtures;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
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
 * Test ortamı verisiyle (kayıtlı Tempo yanıtları, config/ altındaki YAML'lar) Neo4j yazımı. Docker
 * gerektirir. Güven kuralları Analiz Kuralları dokümanındaki değerlerdir; beklenen etki ground-truth.yaml'dan.
 */
@Testcontainers
@SuppressWarnings("unchecked")
class GraphWriterIT {

    // docker-compose.yml ile aynı imaj.
    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    private static final Instant NOW = Instant.parse("2026-12-07T19:20:00Z");
    private static final ConfidenceRules DOC_RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, 7);
    private static final Path CONFIG = Path.of("..", "config");

    private static Driver driver;
    private static Neo4jClient client;
    private static List<RawRelation> traceRecords;
    private static List<ServiceInfo> catalog;

    private final ConfidenceScorer scorer = new ConfidenceScorer(DOC_RULES);
    private final MergeEngine engine = new MergeEngine(scorer);

    @BeforeAll
    static void connectAndCollectTraces() {
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
        client = Neo4jClient.create(driver);

        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        TempoFixtures.serve(server, "load");
        traceRecords = new TraceAdapter(new TempoClient(builder.build()), Duration.ofMinutes(15), 500, true,
                Clock.fixed(NOW, ZoneOffset.UTC)).collect();
        catalog = new CatalogAdapter(CONFIG.resolve("services.yaml")).services();
    }

    @AfterAll
    static void close() {
        driver.close();
    }

    @BeforeEach
    void emptyGraph() {
        client.query("MATCH (n) DETACH DELETE n").run();
    }

    @Test
    void writingSameDataTwiceKeepsNodeAndEdgeCounts() {
        MergeResult result = merge(allRecords(NOW), NOW);

        writer().write(result, meta(), NOW);
        Map<String, Long> nodesAfterFirst = nodeCounts();
        Map<String, Long> edgesAfterFirst = edgeCounts();
        List<String> snapshotAfterFirst = snapshot();
        writer().write(result, meta(), NOW);

        assertThat(nodesAfterFirst).containsKeys("Service", "Endpoint", "Topic");
        // EXPOSES yalnızca StaticAdapter'dan gelir; bu veri setinde yoktur (edgePropertiesAndNodeKeysAreWritten sınar).
        assertThat(edgesAfterFirst).containsKeys("CALLS", "CALLS_ENDPOINT", "PUBLISHES", "CONSUMES", "DEPENDS_ON");
        assertThat(nodeCounts()).isEqualTo(nodesAfterFirst);
        assertThat(edgeCounts()).isEqualTo(edgesAfterFirst);
        assertThat(snapshot()).isEqualTo(snapshotAfterFirst);
    }

    @Test
    void kafkaChainProducesDependsOnFromConsumerToProducer() {
        writer().write(merge(allRecords(NOW), NOW), meta(), NOW);

        Map<String, Object> ledgerToTransfer = dependsOn("ledger", "transfer");
        assertThat(ledgerToTransfer).isNotNull();
        assertThat(ledgerToTransfer.get("type")).isEqualTo("CONSUMES");
        assertThat((List<Object>) ledgerToTransfer.get("via")).containsExactly("kafka:transfer.completed");
        assertThat(dependsOn("notification", "ledger")).isNotNull();
        assertThat(dependsOn("transfer", "ledger")).isNull();
        assertThat(dependsOn("ledger", "notification")).isNull();
    }

    @Test
    void edgePropertiesAndNodeKeysAreWritten() {
        List<RawRelation> records = new ArrayList<>(allRecords(NOW));
        records.add(new RawRelation(RelationType.EXPOSES, NodeRef.service("account"),
                NodeRef.endpoint("account GET /accounts/{accountId}/balance"), Source.STATIC, NOW));
        writer().write(merge(records, NOW), meta(), NOW);

        GroundTruth.Relation call = GroundTruth.relations().stream()
                .filter(r -> r.type() == RelationType.CALLS && r.expectedSources().contains("TRACE"))
                .findFirst().orElseThrow();
        Map<String, Object> props = client.query("""
                        MATCH (:Service {name: $from})-[r:CALLS]->(:Service {name: $to})
                        RETURN r.sources AS sources, r.confidence AS confidence, r.edgeClass AS edgeClass,
                               r.callCount AS callCount, r.errorRate AS errorRate, r.p95Ms AS p95Ms,
                               toString(r.firstSeen) AS firstSeen, toString(r.lastSeen) AS lastSeen,
                               toString(r.traceLastSeen) AS traceLastSeen""")
                .bind(call.from()).to("from").bind(call.to()).to("to").fetch().one().orElseThrow();

        assertThat((List<Object>) props.get("sources")).contains("TRACE");
        assertThat((Long) props.get("confidence")).isBetween(1L, 10L);
        assertThat(props.get("edgeClass")).isIn("KESIN", "POTANSIYEL");
        assertThat((Long) props.get("callCount")).isPositive();
        assertThat(props.get("errorRate")).isNotNull();
        assertThat(props.get("p95Ms")).isNotNull();
        assertThat(props.get("firstSeen")).isNotNull();
        assertThat(props.get("lastSeen")).isNotNull();
        assertThat(props.get("traceLastSeen")).isNotNull();

        Map<String, Object> endpoint = client.query("""
                        MATCH (:Service {name: 'account'})-[:EXPOSES]->(e:Endpoint)
                        RETURN e.key AS key, e.service AS service, e.method AS method, e.pathTemplate AS path
                        """).fetch().one().orElseThrow();
        assertThat(endpoint).containsEntry("key", "account GET /accounts/{id}/balance").containsEntry("service", "account")
                .containsEntry("method", "GET").containsEntry("path", "/accounts/{id}/balance");
        // Trace'te çağrılan endpoint ile statik olarak sunulan endpoint aynı düğümde buluşur.
        assertThat(client.query("""
                        MATCH (:Service)-[:CALLS_ENDPOINT]->(e:Endpoint)<-[:EXPOSES]-(:Service {name: 'account'})
                        RETURN count(e) AS c""").fetchAs(Long.class).one()).hasValueSatisfying(c -> assertThat(c).isPositive());
        Map<String, Object> topic = client.query("""
                        MATCH (t:Topic {key: 'kafka:transfer.completed'})
                        RETURN t.broker AS broker, t.name AS name""").fetch().one().orElseThrow();
        assertThat(topic).containsEntry("broker", "kafka").containsEntry("name", "transfer.completed");
    }

    @Test
    void pathsReachingAccountAreQueryableWithCypher() {
        writer().write(merge(allRecords(NOW), NOW), meta(), NOW);

        Collection<Map<String, Object>> rows = client.query("""
                        MATCH (target:Service {name: 'account'}), (s:Service)
                        WHERE s <> target
                        MATCH p = shortestPath((s)-[:DEPENDS_ON*1..5]->(target))
                        RETURN s.name AS service, length(p) AS distance""").fetch().all();

        List<GroundTruth.Impacted> actual = rows.stream()
                .map(r -> new GroundTruth.Impacted((String) r.get("service"), ((Long) r.get("distance")).intValue()))
                .toList();
        assertThat(actual).containsExactlyInAnyOrderElementsOf(GroundTruth.impactOf("account"));
    }

    @Test
    void serviceMetadataFromCatalogIsWritten() {
        writer().write(merge(allRecords(NOW), NOW), meta(), NOW);

        for (ServiceInfo info : catalog) {
            Map<String, Object> node = client.query("""
                            MATCH (s:Service {name: $name})
                            RETURN s.team AS team, s.domain AS domain, s.contact AS contact, s.tier AS tier,
                                   s.external AS external""")
                    .bind(info.name()).to("name").fetch().one().orElseThrow();
            assertThat(node.get("team")).as(info.name()).isEqualTo(info.team());
            assertThat(node.get("domain")).as(info.name()).isEqualTo(info.domain());
            assertThat(node.get("contact")).as(info.name()).isEqualTo(info.contact());
            assertThat(node.get("tier")).as(info.name()).isEqualTo((long) info.tier());
            assertThat(node.get("external")).as(info.name()).isEqualTo(info.external());
        }
    }

    @Test
    void roundWithoutTraceDoesNotLowerSourcesOrConfidence() {
        writer().write(merge(allRecords(NOW), NOW), meta(), NOW);
        List<String> before = snapshotWithout("lastSeen");

        // Tempo erişilemedi: bu turda yalnızca MANUAL kayıtlar var.
        Instant later = NOW.plus(Duration.ofHours(1));
        writer().write(merge(manualRecords(later), later), meta(), later);

        assertThat(snapshotWithout("lastSeen")).isEqualTo(before);
    }

    @Test
    void sourcesAreUnitedAndTraceTimesKeepTheirExtremes() {
        Instant firstRound = NOW;
        Instant secondRound = NOW.plus(Duration.ofDays(1));
        writer().write(merge(traceRecords, firstRound), meta(), firstRound);
        writer().write(merge(shifted(traceRecords, Duration.ofDays(1)), secondRound), meta(), secondRound);
        // Eski bir gözlemin yeniden gelmesi en yeni TRACE zamanını geri almaz.
        writer().write(merge(allRecords(firstRound), secondRound), meta(), secondRound);

        GroundTruth.Relation call = GroundTruth.relations().stream()
                .filter(r -> r.type() == RelationType.CALLS && r.expectedSources().contains("TRACE"))
                .findFirst().orElseThrow();
        Map<String, Object> props = client.query("""
                        MATCH (:Service {name: $from})-[r:CALLS]->(:Service {name: $to})
                        RETURN r.firstSeen AS firstSeen, r.traceLastSeen AS traceLastSeen""")
                .bind(call.from()).to("from").bind(call.to()).to("to").fetch().one().orElseThrow();
        Instant firstObserved = traceRecords.stream().filter(r -> matches(r, call)).map(RawRelation::observedAt)
                .min(Instant::compareTo).orElseThrow();
        Instant lastObserved = traceRecords.stream().filter(r -> matches(r, call)).map(RawRelation::observedAt)
                .max(Instant::compareTo).orElseThrow();
        assertThat(toInstant(props.get("firstSeen"))).isEqualTo(firstObserved);
        assertThat(toInstant(props.get("traceLastSeen"))).isEqualTo(lastObserved.plus(Duration.ofDays(1)));

        // Yalnızca MANUAL'dan gelen ilişki (#14) ile TRACE'ten gelenler aynı grafta, kaynaklar birleşik.
        GroundTruth.Relation manual = GroundTruth.relations().stream()
                .filter(r -> r.expectedSources().equals(List.of("MANUAL"))).findFirst().orElseThrow();
        assertThat(sourcesOf(manual.from(), manual.to())).containsExactly("MANUAL");
        assertThat(sourcesOf(call.from(), call.to())).contains("TRACE");
    }

    @Test
    void staleTraceEdgeLosesConfidenceAfterStaleDaysWithoutBeingDeleted() {
        writer().write(merge(allRecords(NOW), NOW), meta(), NOW);
        Map<String, Long> edgesBefore = edgeCounts();
        List<String> traceOnly = traceOnlyCallKeys();
        assertThat(traceOnly).as("yalnızca TRACE kaynaklı CALLS kenarı bulunmalı").isNotEmpty();
        List<String> before = snapshotWithout("lastSeen");

        // 6 gün sonra, TRACE görülmeden: bayatlık eşiği (7 gün) aşılmadı.
        Instant sixDays = NOW.plus(Duration.ofDays(6));
        writer().write(merge(manualRecords(sixDays), sixDays), meta(), sixDays);
        assertThat(snapshotWithout("lastSeen")).isEqualTo(before);

        // 8 gün sonra: bayat TRACE puanı (Analiz Kuralları: 4) uygulanır, kenar silinmez.
        Instant eightDays = NOW.plus(Duration.ofDays(8));
        writer().write(merge(manualRecords(eightDays), eightDays), meta(), eightDays);
        assertThat(edgeCounts()).isEqualTo(edgesBefore);
        for (String key : traceOnly) {
            String[] ends = key.split(">");
            Map<String, Object> props = client.query("""
                            MATCH (:Service {name: $from})-[r:CALLS]->(:Service {name: $to})
                            RETURN r.confidence AS confidence, r.edgeClass AS edgeClass, r.sources AS sources,
                                   r.callCount AS callCount""")
                    .bind(ends[0]).to("from").bind(ends[1]).to("to").fetch().one().orElseThrow();
            assertThat(props.get("confidence")).as(key).isEqualTo((long) DOC_RULES.staleTraceScore());
            assertThat(props.get("edgeClass")).as(key).isEqualTo("POTANSIYEL");
            assertThat((List<Object>) props.get("sources")).as(key).containsExactly("TRACE");
            assertThat(props.get("callCount")).as(key).isNotNull();
        }
        // DEPENDS_ON yeni güvenden yeniden türetilir: yalnızca bu bayat kenara dayanan bağımlılık potansiyele düşer.
        assertThat(edgeCounts().get("DEPENDS_ON")).isEqualTo(edgesBefore.get("DEPENDS_ON"));
        for (String key : traceOnly) {
            String[] ends = key.split(">");
            Map<String, Object> dependency = dependsOn(ends[0], ends[1]);
            assertThat(dependency.get("via")).as(key).isEqualTo(List.of());
            assertThat(dependency.get("confidence")).as(key).isEqualTo((long) DOC_RULES.staleTraceScore());
            assertThat(dependency.get("edgeClass")).as(key).isEqualTo("POTANSIYEL");
        }
    }

    @Test
    void failedWriteLeavesNoPartialGraph() {
        writer().write(merge(allRecords(NOW), NOW), meta(), NOW);
        List<String> before = snapshot();
        Map<String, Long> nodesBefore = nodeCounts();

        Instant later = NOW.plus(Duration.ofHours(1));
        List<RawRelation> extra = new ArrayList<>(allRecords(later));
        extra.add(new RawRelation(RelationType.CALLS, NodeRef.service("yeni-servis"),
                NodeRef.service("account"), Source.MANUAL, later));
        GraphWriter failing = writer(new FailingDeriver());

        assertThatThrownBy(() -> failing.write(merge(extra, later), meta(), later))
                .hasMessageContaining("türetme hatası");

        assertThat(nodeCounts()).isEqualTo(nodesBefore);
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void failedFirstWriteLeavesEmptyGraph() {
        GraphWriter failing = writer(new FailingDeriver());

        assertThatThrownBy(() -> failing.write(merge(allRecords(NOW), NOW), meta(), NOW))
                .hasMessageContaining("türetme hatası");

        assertThat(client.query("MATCH (n) RETURN count(n) AS c").fetchAs(Long.class).one()).contains(0L);
    }

    // --- yardımcılar ---

    private GraphWriter writer() {
        return writer(new DependencyDeriver(DOC_RULES.certainThreshold()));
    }

    private GraphWriter writer(DependencyDeriver deriver) {
        return new GraphWriter(client, new Neo4jTransactionManager(driver), scorer, deriver);
    }

    private MergeResult merge(List<RawRelation> records, Instant now) {
        return engine.merge(records, manualAdapter(now).aliases().asMap(), now);
    }

    private ManualAdapter manualAdapter(Instant now) {
        return new ManualAdapter(CONFIG.resolve("dependencies.yaml"), catalog, Clock.fixed(now, ZoneOffset.UTC));
    }

    private List<RawRelation> manualRecords(Instant now) {
        return manualAdapter(now).collect();
    }

    private List<RawRelation> allRecords(Instant now) {
        List<RawRelation> all = new ArrayList<>(traceRecords);
        all.addAll(manualRecords(now));
        return all;
    }

    private static List<RawRelation> shifted(List<RawRelation> records, Duration by) {
        return records.stream().map(r -> new RawRelation(r.type(), r.from(), r.to(), r.source(),
                r.observedAt().plus(by), r.metrics())).toList();
    }

    private static boolean matches(RawRelation r, GroundTruth.Relation truth) {
        return r.type() == truth.type() && r.from().name().equals(truth.from()) && r.to().name().equals(truth.to());
    }

    private List<ServiceMeta> meta() {
        return catalog.stream()
                .map(s -> new ServiceMeta(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external()))
                .toList();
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

    /** Tüm düğüm ve kenarların özellikleriyle sıralı dökümü. */
    private static List<String> snapshot() {
        return snapshotWithout("-");
    }

    private static List<String> snapshotWithout(String ignoredProperty) {
        List<String> lines = new ArrayList<>();
        client.query("""
                        MATCH (n)
                        RETURN labels(n)[0] + ' ' + CASE WHEN n:Service THEN n.name ELSE n.key END AS id,
                               properties(n) AS props""")
                .fetch().all().forEach(r -> lines.add(r.get("id") + " " + render(r.get("props"), ignoredProperty)));
        client.query("""
                        MATCH (a)-[r]->(b)
                        RETURN a.name + ' -' + type(r) + '-> ' + CASE WHEN b:Service THEN b.name ELSE b.key END AS id,
                               properties(r) AS props""")
                .fetch().all().forEach(r -> lines.add(r.get("id") + " " + render(r.get("props"), ignoredProperty)));
        return lines.stream().sorted().toList();
    }

    private static String render(Object props, String ignoredProperty) {
        Map<String, Object> sorted = new TreeMap<>((Map<String, Object>) props);
        sorted.remove(ignoredProperty);
        return sorted.toString();
    }

    private static Map<String, Object> dependsOn(String from, String to) {
        return client.query("""
                        MATCH (:Service {name: $from})-[d:DEPENDS_ON]->(:Service {name: $to})
                        RETURN d.type AS type, d.via AS via, d.confidence AS confidence, d.edgeClass AS edgeClass,
                               d.sources AS sources""")
                .bind(from).to("from").bind(to).to("to").fetch().one().orElse(null);
    }

    private static List<String> sourcesOf(String from, String to) {
        Map<String, Object> row = client
                .query("MATCH (:Service {name: $from})-[r:CALLS]->(:Service {name: $to}) RETURN r.sources AS s")
                .bind(from).to("from").bind(to).to("to").fetch().one().orElseThrow();
        return ((List<?>) row.get("s")).stream().map(String::valueOf).toList();
    }

    private static List<String> traceOnlyCallKeys() {
        return client.query("""
                        MATCH (a:Service)-[r:CALLS]->(b:Service) WHERE r.sources = ['TRACE']
                        RETURN a.name + '>' + b.name AS key ORDER BY key""").fetchAs(String.class).all()
                .stream().toList();
    }

    private static Instant toInstant(Object value) {
        return ((ZonedDateTime) value).toInstant();
    }

    /** Temel kenarlar yazıldıktan sonra, DEPENDS_ON adımında patlar. */
    private static final class FailingDeriver extends DependencyDeriver {

        FailingDeriver() {
            super(DOC_RULES.certainThreshold());
        }

        @Override
        public List<DerivedDependency> derive(Collection<MergedEdge> edges) {
            throw new IllegalStateException("türetme hatası (test)");
        }
    }
}
