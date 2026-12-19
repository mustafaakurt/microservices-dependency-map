package com.depmap.graph;

import static org.assertj.core.api.Assertions.assertThat;

import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import java.util.EnumSet;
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
import org.testcontainers.containers.Neo4jContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * GraphReader'ın Cypher sorguları elle kurulan küçük bir grafa karşı. Servis s'ye gelen çağrılar:
 * a → s (100 çağrı) ve b → s (300 çağrı) TRACE'li CALLS; n → s metriği olmayan CALLS (yalnızca STATIC).
 * Çağrı hacmine girmemesi gerekenler: Kafka (PUBLISHES/CONSUMES) ve CALLS_ENDPOINT sayıları. Docker gerektirir.
 */
@Testcontainers
class GraphReaderIT {

    @Container
    static final Neo4jContainer<?> NEO4J = new Neo4jContainer<>("neo4j:5.26.16-community")
            .withAdminPassword(UUID.randomUUID().toString());

    private static final String GRAPH = """
            CREATE (a:Service {name: 'a', team: 'Ekip A', domain: 'Alan A', contact: '#a', tier: 1, external: false}),
                   (b:Service {name: 'b', team: 'Ekip B', domain: 'Alan B', contact: '#b', tier: 2, external: false}),
                   (c:Service {name: 'c', team: 'Ekip B', domain: 'Alan B', contact: '#b', tier: 3, external: false}),
                   (s:Service {name: 's', team: 'Ekip S', domain: 'Alan S', contact: '#s', tier: 1, external: false}),
                   (x:Service {name: 'x', team: 'Ekip S', domain: 'Alan S', contact: '#s', tier: 1, external: true}),
                   (n:Service {name: 'n'})
            CREATE (a)-[:CALLS {callCount: 100, errorRate: 0.01, p95Ms: 50.0}]->(s),
                   (b)-[:CALLS {callCount: 300, errorRate: 0.05, p95Ms: 30.0}]->(s),
                   (n)-[:CALLS {sources: ['STATIC']}]->(s),
                   (s)-[:CALLS {callCount: 7, errorRate: 0.0, p95Ms: 12.0}]->(x)
            CREATE (t1:Topic {key: 'kafka:s.done', broker: 'kafka', name: 's.done'}),
                   (t0:Topic {key: 'kafka:b.done', broker: 'kafka', name: 'b.done'}),
                   (s)-[:PUBLISHES {callCount: 1000, errorRate: 0.5, p95Ms: 900.0}]->(t1),
                   (c)-[:CONSUMES {callCount: 1000, errorRate: 0.5, p95Ms: 900.0}]->(t1),
                   (b)-[:PUBLISHES {callCount: 20}]->(t0),
                   (s)-[:CONSUMES {callCount: 20}]->(t0)
            CREATE (e1:Endpoint {key: 's GET /items/{id}', service: 's', method: 'GET', pathTemplate: '/items/{id}'}),
                   (e2:Endpoint {key: 's POST /items', service: 's', method: 'POST', pathTemplate: '/items'}),
                   (e3:Endpoint {key: 'x GET /ext', service: 'x', method: 'GET', pathTemplate: '/ext'}),
                   (b)-[:CALLS_ENDPOINT {callCount: 300, errorRate: 0.9, p95Ms: 999.0, confidence: 6}]->(e1),
                   (a)-[:CALLS_ENDPOINT {callCount: 100, confidence: 9}]->(e1),
                   (s)-[:EXPOSES]->(e2),
                   (s)-[:CALLS_ENDPOINT {callCount: 7, confidence: 8}]->(e3)
            CREATE (a)-[:DEPENDS_ON {type: 'CALLS', confidence: 9, edgeClass: 'KESIN', sources: ['TRACE', 'STATIC'],
                                     via: []}]->(s),
                   (c)-[:DEPENDS_ON {type: 'CONSUMES', confidence: 5, edgeClass: 'POTANSIYEL', sources: ['TRACE'],
                                     via: ['kafka:s.done']}]->(s)
            """;

    private static Driver driver;
    private static Neo4jClient client;
    private static GraphReader reader;

    @BeforeAll
    static void connect() {
        driver = GraphDatabase.driver(NEO4J.getBoltUrl(), AuthTokens.basic("neo4j", NEO4J.getAdminPassword()));
        client = Neo4jClient.create(driver);
        reader = new GraphReader(client);
    }

    @AfterAll
    static void close() {
        driver.close();
    }

    @BeforeEach
    void graph() {
        client.query("MATCH (n) DETACH DELETE n").run();
        client.query(GRAPH).run();
    }

    @Test
    void callVolumeIsSumOfIncomingServiceCallsOnly() {
        Map<String, Long> volumes = reader.callVolumes();

        // 100 + 300; n → s'nin callCount'u yok; Kafka (1000, 20) ve CALLS_ENDPOINT (300, 100) sayılmaz.
        assertThat(volumes).containsEntry("s", 400L);
        assertThat(volumes).containsEntry("x", 7L);
        // Trace yoksa 0; gelen çağrısı olmayan servis de tabloda.
        assertThat(volumes).containsEntry("a", 0L).containsEntry("b", 0L).containsEntry("c", 0L)
                .containsEntry("n", 0L).hasSize(6);
    }

    @Test
    void incomingCallsAreServiceToServiceCallsWithoutKafkaOrEndpoints() {
        assertThat(reader.incomingCalls("s")).containsExactlyInAnyOrder(
                new RelationMetrics(100L, 0.01, 50.0),
                new RelationMetrics(300L, 0.05, 30.0),
                RelationMetrics.NONE);
        assertThat(reader.incomingCalls("a")).isEmpty();
    }

    @Test
    void servicesComeFromGraphNodes() {
        List<ServiceNode> services = reader.services();

        assertThat(services).extracting(ServiceNode::name).containsExactly("a", "b", "c", "n", "s", "x");
        assertThat(services).contains(new ServiceNode("s", "Ekip S", "Alan S", "#s", 1, false),
                new ServiceNode("x", "Ekip S", "Alan S", "#s", 1, true),
                // Katalogda olmayan servis: tier null, external false.
                new ServiceNode("n", null, null, null, null, false));
    }

    @Test
    void dependenciesAreReadFromDependsOnWithEdgeClass() {
        assertThat(reader.dependencies()).containsExactlyInAnyOrder(
                new DerivedDependency("a", "s", RelationType.CALLS, 9, EdgeClass.KESIN,
                        EnumSet.of(Source.TRACE, Source.STATIC), List.of()),
                new DerivedDependency("c", "s", RelationType.CONSUMES, 5, EdgeClass.POTANSIYEL,
                        EnumSet.of(Source.TRACE), List.of("kafka:s.done")));
    }

    @Test
    void endpointsAreExposedOrOwnedWithCallers() {
        assertThat(reader.endpoints("s")).containsExactly(
                new EndpointNode("POST", "/items", List.of()),
                new EndpointNode("GET", "/items/{id}", List.of(new EndpointCaller("a", 9), new EndpointCaller("b", 6))));
        assertThat(reader.endpoints("a")).isEmpty();
    }

    @Test
    void topicsArePublishedAndConsumed() {
        assertThat(reader.topics("s")).isEqualTo(new TopicLinks(List.of("kafka:s.done"), List.of("kafka:b.done")));
        assertThat(reader.topics("a")).isEqualTo(new TopicLinks(List.of(), List.of()));
    }

    @Test
    void emptyGraphHasNoServices() {
        client.query("MATCH (n) DETACH DELETE n").run();

        assertThat(reader.services()).isEmpty();
        assertThat(reader.dependencies()).isEmpty();
        assertThat(reader.callVolumes()).isEmpty();
    }
}
