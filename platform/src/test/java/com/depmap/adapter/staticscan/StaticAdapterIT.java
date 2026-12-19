package com.depmap.adapter.staticscan;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.adapter.trace.TempoClient;
import com.depmap.adapter.trace.TraceAdapter;
import com.depmap.graph.GraphWriter;
import com.depmap.graph.ServiceMeta;
import com.depmap.merge.ConfidenceRules;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.MergeEngine;
import com.depmap.testsupport.TempoFixtures;
import com.depmap.testsupport.TestbedServices;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * StaticAdapter'ın test ortamı taraması, gerçek MergeEngine ve GraphWriter ile Neo4j'ye yazılır. Docker gerektirir.
 * Güven kuralları Analiz Kuralları dokümanındaki değerlerdir.
 */
@Testcontainers
@SuppressWarnings("unchecked")
class StaticAdapterIT {

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    private static final Instant NOW = Instant.parse("2026-12-07T19:20:00Z");
    private static final ConfidenceRules DOC_RULES = new ConfidenceRules(7, 7, 3, 4, 100, 7, 7);

    private static Driver driver;
    private static Neo4jClient client;

    private final ConfidenceScorer scorer = new ConfidenceScorer(DOC_RULES);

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
    }

    @Test
    void exposedEndpointsAreWrittenThroughGraphWriter() {
        List<RawRelation> records = staticRecords();
        long exposes = records.stream().filter(r -> r.type() == RelationType.EXPOSES).count();

        write(records);

        assertThat(exposes).isPositive();
        assertThat(client.query("MATCH (:Service)-[r:EXPOSES]->(:Endpoint) RETURN count(r)")
                .fetchAs(Long.class).one()).contains(exposes);
        assertThat(client.query("""
                        MATCH (s:Service)-[:EXPOSES]->(e:Endpoint) WHERE e.service <> s.name RETURN count(e)""")
                .fetchAs(Long.class).one()).contains(0L);
    }

    /**
     * account'un bakiye ucu üç kayıttan gelir: account'un EXPOSES kaydı, transfer'deki Feign'in (name =
     * "account-service") CALLS_ENDPOINT kaydı ve trace'teki çağrı. Alias ve yol normalizasyonundan sonra tek
     * Endpoint düğümünde buluşmalıdır.
     */
    @Test
    void endpointFromExposesFeignAndTraceMergesIntoOneNode() {
        String key = "account GET /accounts/{id}/balance";
        List<RawRelation> records = new ArrayList<>(staticRecords());
        records.addAll(traceRecords());

        write(records);

        assertThat(client.query("MATCH (e:Endpoint {key: $key}) RETURN count(e)").bind(key).to("key")
                .fetchAs(Long.class).one()).contains(1L);
        assertThat(client.query("MATCH (e:Endpoint) WHERE e.service = 'account-service' OR e.key STARTS WITH "
                + "'account-service ' RETURN count(e)").fetchAs(Long.class).one()).contains(0L);
        assertThat(client.query("MATCH (s:Service {name: 'account-service'}) RETURN count(s)")
                .fetchAs(Long.class).one()).contains(0L);

        assertThat(client.query("MATCH (:Service {name: 'account'})-[r:EXPOSES]->(:Endpoint {key: $key}) "
                + "RETURN count(r)").bind(key).to("key").fetchAs(Long.class).one()).contains(1L);
        Map<String, Object> call = client.query("""
                        MATCH (:Service {name: 'transfer'})-[r:CALLS_ENDPOINT]->(:Endpoint {key: $key})
                        RETURN r.sources AS sources""").bind(key).to("key").fetch().one().orElseThrow();
        assertThat((List<Object>) call.get("sources")).containsExactlyInAnyOrder("TRACE", "STATIC");
    }

    private List<RawRelation> staticRecords() {
        return new StaticAdapter(TestbedServices.roots(), new ServiceScanner(ServiceScanner.defaultDetectors()),
                Clock.fixed(NOW, ZoneOffset.UTC)).collect();
    }

    private static List<RawRelation> traceRecords() {
        RestClient.Builder builder = RestClient.builder().baseUrl(TempoFixtures.BASE_URL);
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        TempoFixtures.serve(server, "load");
        return new TraceAdapter(new TempoClient(builder.build()), Duration.ofMinutes(15), 500, true,
                Clock.fixed(NOW, ZoneOffset.UTC)).collect();
    }

    private void write(List<RawRelation> records) {
        List<ServiceInfo> catalog = new CatalogAdapter(TestbedServices.CONFIG.resolve("services.yaml")).services();
        List<ServiceMeta> meta = catalog.stream()
                .map(s -> new ServiceMeta(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external()))
                .toList();
        GraphWriter writer = new GraphWriter(client, new Neo4jTransactionManager(driver), scorer,
                new DependencyDeriver(DOC_RULES.certainThreshold()));
        writer.write(new MergeEngine(scorer).merge(records, TestbedServices.aliases(), NOW), meta, NOW);
    }
}
