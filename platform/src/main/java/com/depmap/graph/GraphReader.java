package com.depmap.graph;

import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.neo4j.driver.exceptions.AuthenticationException;
import org.neo4j.driver.exceptions.ServiceUnavailableException;
import org.neo4j.driver.exceptions.SessionExpiredException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.data.neo4j.core.Neo4jClient;

/**
 * Analiz ve API için grafı Neo4j'den okur; tek veri kaynağı graftır (katalog dosyası okunmaz).
 * Neo4j'ye ulaşılamazsa {@link GraphUnavailableException} atar; sorgu hataları gibi programlama
 * hataları olduğu gibi yükselir.
 */
public class GraphReader {

    private static final String SERVICES = """
            MATCH (s:Service)
            RETURN s.name AS name, s.team AS team, s.domain AS domain, s.contact AS contact,
                   s.tier AS tier, coalesce(s.external, false) AS external
            ORDER BY name
            """;

    private static final String DEPENDENCIES = """
            MATCH (a:Service)-[d:DEPENDS_ON]->(b:Service)
            RETURN a.name AS from, b.name AS to, d.type AS type, d.confidence AS confidence,
                   d.edgeClass AS edgeClass, d.sources AS sources, d.via AS via
            """;

    // Çağrı hacmi yalnızca başka bir servisten gelen CALLS kenarlarının callCount toplamıdır. Kafka
    // mesajları (PUBLISHES/CONSUMES) çağrı sayılmaz; CALLS_ENDPOINT aynı çağrıları endpoint düzeyinde
    // tekrar saydığı için eklenmez. callCount'u olmayan (trace'siz) kenar ve hiç gelen çağrısı olmayan
    // servis 0 verir.
    private static final String CALL_VOLUMES = """
            MATCH (s:Service)
            OPTIONAL MATCH (:Service)-[c:CALLS]->(s)
            RETURN s.name AS service, coalesce(sum(c.callCount), 0) AS volume
            """;

    // Harita kenarının metrikleri (API sözleşmesi bölüm 3): servisten servise CALLS kenarı. lastSeen trace'in
    // son görülme anıdır; trace'siz kenarda null, böylece metrik alanlarıyla birlikte "ölçülmedi" der.
    private static final String CALL_EDGES = """
            MATCH (a:Service)-[c:CALLS]->(b:Service)
            RETURN a.name AS from, b.name AS to, c.callCount AS callCount, c.errorRate AS errorRate,
                   c.p95Ms AS p95Ms, c.traceLastSeen AS lastSeen
            """;

    // Aynı kural: yalnızca servisten servise CALLS; Kafka ve CALLS_ENDPOINT hariç.
    private static final String INCOMING_CALLS = """
            MATCH (:Service)-[c:CALLS]->(:Service {name: $name})
            RETURN c.callCount AS callCount, c.errorRate AS errorRate, c.p95Ms AS p95Ms
            """;

    // Servisin endpoint'i: sunduğu (EXPOSES) ya da anahtarı servise ait olan (trace'te çağrılan) düğüm.
    private static final String ENDPOINTS = """
            MATCH (e:Endpoint)
            WHERE e.service = $name OR EXISTS { (:Service {name: $name})-[:EXPOSES]->(e) }
            OPTIONAL MATCH (c:Service)-[r:CALLS_ENDPOINT]->(e)
            RETURN e.method AS method, e.pathTemplate AS path,
                   collect(CASE WHEN c IS NULL THEN NULL ELSE {service: c.name, confidence: r.confidence} END) AS callers
            ORDER BY path, method
            """;

    private static final String TOPICS = """
            MATCH (:Service {name: $name})-[r:PUBLISHES|CONSUMES]->(t:Topic)
            RETURN type(r) AS type, t.key AS key
            ORDER BY key
            """;

    private final Neo4jClient client;

    public GraphReader(Neo4jClient client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    /** Tüm Service düğümleri, ada göre sıralı; boşsa henüz hiç toplama yazılmamıştır. */
    public List<ServiceNode> services() {
        return read(() -> client.query(SERVICES).fetch().all().stream()
                .map(r -> new ServiceNode((String) r.get("name"), (String) r.get("team"), (String) r.get("domain"),
                        (String) r.get("contact"), toInteger(r.get("tier")), (Boolean) r.get("external")))
                .toList());
    }

    /** Türetilmiş {@code DEPENDS_ON} kenarları; sınıf depoda {@code edgeClass} özelliğindedir. */
    public List<DerivedDependency> dependencies() {
        return read(() -> client.query(DEPENDENCIES).fetch().all().stream()
                .map(r -> new DerivedDependency((String) r.get("from"), (String) r.get("to"),
                        RelationType.valueOf((String) r.get("type")), ((Number) r.get("confidence")).intValue(),
                        EdgeClass.valueOf((String) r.get("edgeClass")), sources(r.get("sources")),
                        strings(r.get("via"))))
                .toList());
    }

    /** Servis başına gelen çağrı hacmi; her servis tabloda, trace yoksa 0. */
    public Map<String, Long> callVolumes() {
        return read(() -> {
            Map<String, Long> volumes = new TreeMap<>();
            client.query(CALL_VOLUMES).fetch().all()
                    .forEach(r -> volumes.put((String) r.get("service"), ((Number) r.get("volume")).longValue()));
            return volumes;
        });
    }

    /** Servisten servise tüm CALLS kenarları ve trace metrikleri. */
    public List<CallEdge> callEdges() {
        return read(() -> client.query(CALL_EDGES).fetch().all().stream()
                .map(r -> new CallEdge((String) r.get("from"), (String) r.get("to"),
                        new RelationMetrics(toLong(r.get("callCount")), toDouble(r.get("errorRate")),
                                toDouble(r.get("p95Ms"))),
                        r.get("lastSeen") == null ? null : ((ZonedDateTime) r.get("lastSeen")).toInstant()))
                .toList());
    }

    /** Servise başka servislerden gelen CALLS kenarlarının metrikleri; trace'siz kenarda alanlar null. */
    public List<RelationMetrics> incomingCalls(String service) {
        return read(() -> client.query(INCOMING_CALLS).bind(service).to("name").fetch().all().stream()
                .map(r -> new RelationMetrics(toLong(r.get("callCount")), toDouble(r.get("errorRate")),
                        toDouble(r.get("p95Ms"))))
                .toList());
    }

    /** Servisin endpoint'leri ve her birini çağıran servisler; yola, sonra metoda göre sıralı. */
    public List<EndpointNode> endpoints(String service) {
        return read(() -> client.query(ENDPOINTS).bind(service).to("name").fetch().all().stream()
                .map(r -> new EndpointNode((String) r.get("method"), (String) r.get("path"),
                        callers(r.get("callers"))))
                .toList());
    }

    public TopicLinks topics(String service) {
        return read(() -> {
            List<String> publishes = new ArrayList<>();
            List<String> consumes = new ArrayList<>();
            for (Map<String, Object> r : client.query(TOPICS).bind(service).to("name").fetch().all()) {
                (RelationType.PUBLISHES.name().equals(r.get("type")) ? publishes : consumes).add((String) r.get("key"));
            }
            return new TopicLinks(publishes, consumes);
        });
    }

    private static <T> T read(Supplier<T> query) {
        try {
            return query.get();
        } catch (RuntimeException e) {
            if (isConnectionFailure(e)) {
                throw new GraphUnavailableException("Neo4j'ye ulaşılamıyor: " + e.getMessage(), e);
            }
            throw e;
        }
    }

    /** Spring çevirisi (TransientDataAccess..., DataAccessResourceFailure) ya da ham sürücü hatası. */
    private static boolean isConnectionFailure(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ServiceUnavailableException || t instanceof SessionExpiredException
                    || t instanceof AuthenticationException || t instanceof TransientDataAccessException
                    || t instanceof DataAccessResourceFailureException) {
                return true;
            }
        }
        return false;
    }

    private static Set<Source> sources(Object value) {
        Set<Source> sources = EnumSet.noneOf(Source.class);
        strings(value).forEach(s -> sources.add(Source.valueOf(s)));
        return sources;
    }

    private static List<String> strings(Object value) {
        if (value == null) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (Object o : (Collection<?>) value) {
            if (o != null) {
                result.add((String) o);
            }
        }
        return result;
    }

    private static List<EndpointCaller> callers(Object value) {
        List<EndpointCaller> result = new ArrayList<>();
        for (Object o : (Collection<?>) value) {
            Map<?, ?> m = (Map<?, ?>) o;
            result.add(new EndpointCaller((String) m.get("service"), ((Number) m.get("confidence")).intValue()));
        }
        result.sort(Comparator.comparing(EndpointCaller::service));
        return result;
    }

    private static Integer toInteger(Object value) {
        return value == null ? null : ((Number) value).intValue();
    }

    private static Long toLong(Object value) {
        return value == null ? null : ((Number) value).longValue();
    }

    private static Double toDouble(Object value) {
        return value == null ? null : ((Number) value).doubleValue();
    }
}
