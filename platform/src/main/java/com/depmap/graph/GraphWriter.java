package com.depmap.graph;

import com.depmap.adapter.NodeKind;
import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.Confidence;
import com.depmap.merge.ConfidenceScorer;
import com.depmap.merge.DependencyDeriver;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import com.depmap.merge.MergeResult;
import com.depmap.merge.MergedEdge;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.springframework.data.neo4j.core.Neo4jClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Birleştirme çıktısını Neo4j'ye idempotent yazar ve {@code DEPENDS_ON} kenarlarını depodaki tüm
 * temel kenarlardan yeniden türetir. Bir tur tek transaction'dır: herhangi bir adım hata verirse
 * graf turdan önceki hâlinde kalır.
 *
 * <p>Kenar yazımı birleşimdir, üzerine yazma değil: bir kaynağın (ör. Tempo) erişilemediği tur,
 * o kaynağın daha önce doğruladığı kenarları geri almaz.
 */
public class GraphWriter {

    private static final List<RelationType> BASE_TYPES = List.of(RelationType.EXPOSES, RelationType.CALLS,
            RelationType.CALLS_ENDPOINT, RelationType.PUBLISHES, RelationType.CONSUMES);

    // Şema komutları veri yazımıyla aynı transaction'da çalışamaz; IF NOT EXISTS ile tekrar güvenlidir.
    private static final List<String> SCHEMA = List.of(
            "CREATE CONSTRAINT service_name IF NOT EXISTS FOR (s:Service) REQUIRE s.name IS UNIQUE",
            "CREATE CONSTRAINT endpoint_key IF NOT EXISTS FOR (e:Endpoint) REQUIRE e.key IS UNIQUE",
            "CREATE CONSTRAINT topic_key IF NOT EXISTS FOR (t:Topic) REQUIRE t.key IS UNIQUE");

    private static final String WRITE_SERVICES = """
            UNWIND $services AS s
            MERGE (n:Service {name: s.name})
            SET n.team = s.team, n.domain = s.domain, n.contact = s.contact, n.tier = s.tier, n.external = s.external
            """;

    // Etiket, anahtar ve kenar tipi enum'dan gelir (dışarıdan girdi değildir); Cypher bunları parametre almaz.
    private static final String WRITE_EDGES = """
            UNWIND $rows AS row
            MERGE (a:Service {name: row.from})
            MERGE (b:%s {%s: row.to})
            SET b += row.toProps
            MERGE (a)-[r:%s]->(b)
            ON CREATE SET r.firstSeen = row.firstSeen, r.sources = []
            WITH r, row,
                 row.traceLastSeen IS NOT NULL
                     AND (r.traceLastSeen IS NULL OR row.traceLastSeen >= r.traceLastSeen) AS newerTrace
            SET r.sources = r.sources + [s IN row.sources WHERE NOT s IN r.sources],
                r.firstSeen = CASE WHEN row.firstSeen < r.firstSeen THEN row.firstSeen ELSE r.firstSeen END,
                r.lastSeen = CASE WHEN r.lastSeen IS NULL OR row.lastSeen > r.lastSeen
                                  THEN row.lastSeen ELSE r.lastSeen END,
                r.traceLastSeen = CASE WHEN newerTrace THEN row.traceLastSeen ELSE r.traceLastSeen END,
                r.callCount = CASE WHEN newerTrace THEN row.callCount ELSE r.callCount END,
                r.errorRate = CASE WHEN newerTrace THEN row.errorRate ELSE r.errorRate END,
                r.p95Ms = CASE WHEN newerTrace THEN row.p95Ms ELSE r.p95Ms END,
                r.confidence = row.confidence,
                r.edgeClass = row.edgeClass
            """;

    private static final String READ_BASE_EDGES = """
            MATCH (a:Service)-[r:EXPOSES|CALLS|CALLS_ENDPOINT|PUBLISHES|CONSUMES]->(b)
            RETURN elementId(r) AS id, type(r) AS type, a.name AS from, labels(b)[0] AS toLabel, CASE WHEN b:Service THEN b.name ELSE b.key END AS to,
                   r.sources AS sources, r.confidence AS confidence, r.edgeClass AS edgeClass,
                   r.callCount AS callCount, r.errorRate AS errorRate, r.p95Ms AS p95Ms,
                   r.firstSeen AS firstSeen, r.lastSeen AS lastSeen, r.traceLastSeen AS traceLastSeen
            """;

    private static final String WRITE_SCORES = """
            UNWIND $rows AS row
            MATCH ()-[r]->() WHERE elementId(r) = row.id
            SET r.sources = row.sources, r.confidence = row.confidence, r.edgeClass = row.edgeClass
            """;

    private static final String DELETE_DEPENDENCIES = "MATCH (:Service)-[d:DEPENDS_ON]->(:Service) DELETE d";

    private static final String WRITE_DEPENDENCIES = """
            UNWIND $rows AS row
            MATCH (a:Service {name: row.from}), (b:Service {name: row.to})
            CREATE (a)-[:DEPENDS_ON {type: row.type, confidence: row.confidence, edgeClass: row.edgeClass,
                                     sources: row.sources, via: row.via}]->(b)
            """;

    private static final String COUNTS = """
            CALL { MATCH (s:Service) RETURN count(s) AS services }
            CALL { MATCH (:Service)-[r:CALLS|PUBLISHES|CONSUMES]->() RETURN count(r) AS edges }
            CALL { MATCH (:Service)-[d:DEPENDS_ON]->(:Service) RETURN count(d) AS dependsOn }
            RETURN services, edges, dependsOn
            """;

    private final Neo4jClient client;
    private final TransactionTemplate transaction;
    private final ConfidenceScorer scorer;
    private final DependencyDeriver deriver;
    private volatile boolean schemaReady;

    public GraphWriter(Neo4jClient client, PlatformTransactionManager transactionManager, ConfidenceScorer scorer,
            DependencyDeriver deriver) {
        this.client = Objects.requireNonNull(client, "client");
        this.transaction = new TransactionTemplate(Objects.requireNonNull(transactionManager, "transactionManager"));
        this.scorer = Objects.requireNonNull(scorer, "scorer");
        this.deriver = Objects.requireNonNull(deriver, "deriver");
    }

    /**
     * @param result bu turun birleştirilmiş kenarları (bir kaynak başarısızsa eksik olabilir)
     * @param services katalog meta verisi
     * @param now bayatlığın ölçüldüğü an
     */
    /** Durum ekranı için sayılar; temel kenarlardan yalnızca servisler arası ilişki tipleri sayılır. */
    public GraphCounts counts() {
        return client.query(COUNTS).fetchAs(GraphCounts.class)
                .mappedBy((types, record) -> new GraphCounts(record.get("services").asLong(),
                        record.get("edges").asLong(), record.get("dependsOn").asLong()))
                .one().orElseThrow();
    }

    public void write(MergeResult result, Collection<ServiceMeta> services, Instant now) {
        Objects.requireNonNull(result, "result");
        Objects.requireNonNull(services, "services");
        Objects.requireNonNull(now, "now");
        ensureSchema();
        transaction.executeWithoutResult(status -> {
            writeServices(services);
            writeEdges(result.edges());
            writeDependencies(deriver.derive(rescore(readBaseEdges(), now)));
        });
    }

    private void ensureSchema() {
        if (!schemaReady) {
            SCHEMA.forEach(statement -> client.query(statement).run());
            schemaReady = true;
        }
    }

    private void writeServices(Collection<ServiceMeta> services) {
        List<Map<String, Object>> rows = new ArrayList<>(services.size());
        for (ServiceMeta s : services) {
            Map<String, Object> row = new HashMap<>();
            row.put("name", s.name());
            row.put("team", s.team());
            row.put("domain", s.domain());
            row.put("contact", s.contact());
            row.put("tier", s.tier());
            row.put("external", s.external());
            rows.add(row);
        }
        client.query(WRITE_SERVICES).bind(rows).to("services").run();
    }

    private void writeEdges(List<MergedEdge> edges) {
        for (RelationType type : BASE_TYPES) {
            for (NodeKind toKind : NodeKind.values()) {
                List<Map<String, Object>> rows = edges.stream()
                        .filter(e -> e.type() == type && e.to().kind() == toKind && e.from().kind() == NodeKind.SERVICE)
                        .map(GraphWriter::edgeRow)
                        .toList();
                if (!rows.isEmpty()) {
                    String query = String.format(WRITE_EDGES, label(toKind), keyProperty(toKind), type.name());
                    client.query(query).bind(rows).to("rows").run();
                }
            }
        }
    }

    private static Map<String, Object> edgeRow(MergedEdge e) {
        Map<String, Object> row = new HashMap<>();
        row.put("from", e.from().name());
        row.put("to", e.to().name());
        row.put("toProps", nodeProperties(e.to()));
        row.put("sources", e.sources().stream().map(Enum::name).toList());
        row.put("confidence", e.confidence());
        row.put("edgeClass", e.edgeClass().name());
        row.put("callCount", e.metrics().callCount());
        row.put("errorRate", e.metrics().errorRate());
        row.put("p95Ms", e.metrics().p95Millis());
        row.put("firstSeen", utc(e.firstSeen()));
        row.put("lastSeen", utc(e.lastSeen()));
        row.put("traceLastSeen", utc(e.traceLastSeen()));
        return row;
    }

    /** Endpoint anahtarı {@code servis METOT /yol}, topic anahtarı {@code broker:ad} biçimindedir (Mimari bölüm 4). */
    private static Map<String, Object> nodeProperties(NodeRef node) {
        Map<String, Object> props = new HashMap<>();
        if (node.kind() == NodeKind.ENDPOINT) {
            String[] parts = node.name().split(" ", 3);
            if (parts.length == 3) {
                props.put("service", parts[0]);
                props.put("method", parts[1]);
                props.put("pathTemplate", parts[2]);
            }
        } else if (node.kind() == NodeKind.TOPIC) {
            int colon = node.name().indexOf(':');
            props.put("broker", colon > 0 ? node.name().substring(0, colon) : null);
            props.put("name", colon > 0 ? node.name().substring(colon + 1) : node.name());
        }
        return props;
    }

    /**
     * Güven, kenarın birleşmiş durumundan (tüm turların kaynakları, en yeni TRACE gözlemi) yeniden
     * hesaplanır. Bu turda görülmeyen kenar da puanlanır: TRACE gözlemi bayatladıysa güveni düşer.
     */
    private List<MergedEdge> rescore(List<StoredEdge> stored, Instant now) {
        List<MergedEdge> rescored = new ArrayList<>(stored.size());
        List<Map<String, Object>> rows = new ArrayList<>(stored.size());
        for (StoredEdge s : stored) {
            MergedEdge e = s.edge();
            Confidence c = scorer.score(e.sources(), e.metrics().callCount(), e.traceLastSeen(), now);
            rescored.add(new MergedEdge(e.type(), e.from(), e.to(), e.sources(), c.value(), c.edgeClass(),
                    e.metrics(), e.firstSeen(), e.lastSeen(), e.traceLastSeen()));
            Map<String, Object> row = new HashMap<>();
            row.put("id", s.id());
            // Birleşim sırası turlara göre değişir; kaynaklar sabit sıraya (TRACE, STATIC, MANUAL) dizilir.
            row.put("sources", e.sources().stream().map(Enum::name).toList());
            row.put("confidence", c.value());
            row.put("edgeClass", c.edgeClass().name());
            rows.add(row);
        }
        client.query(WRITE_SCORES).bind(rows).to("rows").run();
        return rescored;
    }

    /** Depodaki tüm temel kenarlar; bu turda görülmeyenler dahil. */
    private List<StoredEdge> readBaseEdges() {
        List<StoredEdge> edges = new ArrayList<>();
        for (Map<String, Object> r : client.query(READ_BASE_EDGES).fetch().all()) {
            Set<Source> sources = EnumSet.noneOf(Source.class);
            ((List<?>) r.get("sources")).forEach(s -> sources.add(Source.valueOf((String) s)));
            RelationMetrics metrics = new RelationMetrics((Long) r.get("callCount"), (Double) r.get("errorRate"),
                    (Double) r.get("p95Ms"));
            edges.add(new StoredEdge((String) r.get("id"), new MergedEdge(RelationType.valueOf((String) r.get("type")),
                    NodeRef.service((String) r.get("from")),
                    new NodeRef((String) r.get("to"), kindOf((String) r.get("toLabel"))),
                    sources, ((Long) r.get("confidence")).intValue(), EdgeClass.valueOf((String) r.get("edgeClass")),
                    metrics, instant(r.get("firstSeen")), instant(r.get("lastSeen")),
                    instant(r.get("traceLastSeen")))));
        }
        return edges;
    }

    private record StoredEdge(String id, MergedEdge edge) {
    }

    private void writeDependencies(List<DerivedDependency> dependencies) {
        List<Map<String, Object>> rows = new ArrayList<>(dependencies.size());
        for (DerivedDependency d : dependencies) {
            Map<String, Object> row = new HashMap<>();
            row.put("from", d.from());
            row.put("to", d.to());
            row.put("type", d.type().name());
            row.put("confidence", d.confidence());
            row.put("edgeClass", d.edgeClass().name());
            row.put("sources", d.sources().stream().map(Enum::name).toList());
            row.put("via", d.via());
            rows.add(row);
        }
        // Türetilmiş kenar her tur baştan yazılır; temel kenarlar silinmez.
        client.query(DELETE_DEPENDENCIES).run();
        client.query(WRITE_DEPENDENCIES).bind(rows).to("rows").run();
    }

    private static String label(NodeKind kind) {
        switch (kind) {
            case SERVICE:
                return "Service";
            case ENDPOINT:
                return "Endpoint";
            case TOPIC:
                return "Topic";
            default:
                throw new IllegalArgumentException("bilinmeyen düğüm tipi: " + kind);
        }
    }

    private static String keyProperty(NodeKind kind) {
        return kind == NodeKind.SERVICE ? "name" : "key";
    }

    private static NodeKind kindOf(String label) {
        for (NodeKind kind : NodeKind.values()) {
            if (label(kind).equals(label)) {
                return kind;
            }
        }
        throw new IllegalStateException("beklenmeyen düğüm etiketi: " + label);
    }

    private static ZonedDateTime utc(Instant instant) {
        return instant == null ? null : instant.atZone(ZoneOffset.UTC);
    }

    private static Instant instant(Object value) {
        return value == null ? null : ((ZonedDateTime) value).toInstant();
    }
}
