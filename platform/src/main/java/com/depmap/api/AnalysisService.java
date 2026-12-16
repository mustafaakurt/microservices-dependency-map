package com.depmap.api;

import com.depmap.adapter.RelationType;
import com.depmap.analysis.CallMetricsSummary;
import com.depmap.analysis.GraphMetrics;
import com.depmap.analysis.GraphMetricsCalculator;
import com.depmap.analysis.ImpactAnalyzer;
import com.depmap.analysis.ImpactResult;
import com.depmap.analysis.ImpactedService;
import com.depmap.analysis.RiskAssessment;
import com.depmap.analysis.RiskScorer;
import com.depmap.analysis.ServiceMetrics;
import com.depmap.api.dto.CallMetricsView;
import com.depmap.api.dto.CriticalityRow;
import com.depmap.api.dto.CycleView;
import com.depmap.api.dto.DependencyLink;
import com.depmap.api.dto.EndpointView;
import com.depmap.api.dto.GraphEdgeView;
import com.depmap.api.dto.GraphNodeView;
import com.depmap.api.dto.GraphResponse;
import com.depmap.api.dto.ImpactResponse;
import com.depmap.api.dto.ImpactSummary;
import com.depmap.api.dto.ImpactedItem;
import com.depmap.api.dto.RiskFactorView;
import com.depmap.api.dto.ServiceDetail;
import com.depmap.api.dto.ServiceSummary;
import com.depmap.api.dto.TeamGroup;
import com.depmap.api.dto.TeamView;
import com.depmap.api.dto.TopicView;
import com.depmap.graph.CallEdge;
import com.depmap.graph.EndpointNode;
import com.depmap.graph.GraphReader;
import com.depmap.graph.ServiceNode;
import com.depmap.graph.TopicLinks;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import com.depmap.merge.EndpointNormalizer;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Grafı okur, analiz çekirdeğini (etki, graf ölçümleri, risk) çalıştırır ve API yanıtlarını kurar.
 * Her istek grafı Neo4j'den yeniden okur; bellekte durum tutulmaz, böylece yeniden başlatma sonrası da
 * Neo4j'deki veri geçerlidir.
 *
 * <p>Ölçümler ve risk, Neo4j'deki tüm Service düğümleri için hesaplanır; hiç bağımlılık kenarı olmayan
 * servisin skoru yalnızca tier'dan gelir (Analiz Kuralları bölüm 5).
 *
 * <p>Yuvarlama tüm uçlarda aynıdır: skor ve puanlar 1, ham değerler (betweenness dahil) 3 ondalık.
 */
public class AnalysisService {

    // Üst sınır analysis.maxDepth ayarından gelir (Analiz Kuralları bölüm 7).
    static final int MIN_DEPTH = 1;

    // Güven skoru ölçeği (Analiz Kuralları bölüm 2); minConfidence varsayılanı sözleşme bölüm 3'ten.
    static final int MIN_CONFIDENCE = 1;
    static final int MAX_CONFIDENCE = 10;

    static final String VIEW_DEPENDENCIES = "dependencies";
    static final String VIEW_FULL = "full";
    static final String NODE_TYPE_SERVICE = "SERVICE";

    private static final int SCORE_DECIMALS = 1;
    private static final int RAW_DECIMALS = 3;

    static final String GRANULARITY_SERVICE = "SERVICE";
    static final String GRANULARITY_ENDPOINT = "ENDPOINT";
    static final String NO_ENDPOINT_DATA_WARNING = "bu serviste endpoint verisi yok, servis seviyesine düşüldü";
    static final String NO_CALLER_OBSERVED_WARNING = "bu endpoint’i çağıran gözlenmedi";

    // "METOT /yol": metot harflerden, yol eğik çizgiyle başlar; boşluk ayırır.
    private static final Pattern ENDPOINT_PARAM = Pattern.compile("([A-Za-z]+)\\s+(/\\S*)");

    // Benzer servis önerisi için en fazla düzenleme mesafesi (yazım hatası ölçeği).
    private static final int MAX_SUGGESTION_DISTANCE = 2;

    private final GraphReader reader;
    private final ImpactAnalyzer impactAnalyzer;
    private final GraphMetricsCalculator metricsCalculator;
    private final RiskScorer riskScorer;
    private final int defaultDepth;
    private final int maxDepth;
    private final Clock clock;

    public AnalysisService(GraphReader reader, ImpactAnalyzer impactAnalyzer, GraphMetricsCalculator metricsCalculator,
            RiskScorer riskScorer, int defaultDepth, int maxDepth, Clock clock) {
        this.reader = Objects.requireNonNull(reader, "reader");
        this.impactAnalyzer = Objects.requireNonNull(impactAnalyzer, "impactAnalyzer");
        this.metricsCalculator = Objects.requireNonNull(metricsCalculator, "metricsCalculator");
        this.riskScorer = Objects.requireNonNull(riskScorer, "riskScorer");
        this.defaultDepth = defaultDepth;
        this.maxDepth = maxDepth;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public ImpactResponse impact(String service, String endpoint, Integer depth) {
        if (service == null || service.isBlank()) {
            throw ApiException.invalidParameter("Zorunlu parametre eksik: service",
                    "Değişen servisin adını verin, örn. /api/v1/impact?service=<ad>");
        }
        int effectiveDepth = depth == null ? defaultDepth : depth;
        if (effectiveDepth < MIN_DEPTH || effectiveDepth > maxDepth) {
            throw invalidDepth(String.valueOf(depth));
        }

        String requested = endpoint == null || endpoint.isBlank() ? null : normalizeEndpoint(endpoint);

        Snapshot graph = load();
        ServiceNode changed = graph.require(service);
        Set<String> warnings = new LinkedHashSet<>();
        String granularity = GRANULARITY_SERVICE;
        ImpactResult result;
        List<EndpointNode> endpoints = requested == null ? List.of() : reader.endpoints(changed.name());
        if (requested != null && !endpoints.isEmpty()) {
            EndpointNode target = findEndpoint(endpoints, changed.name(), requested);
            granularity = GRANULARITY_ENDPOINT;
            if (target.callers().isEmpty()) {
                warnings.add(NO_CALLER_OBSERVED_WARNING);
                result = new ImpactResult(changed.name(), effectiveDepth, List.of(), false);
            } else {
                Map<String, Integer> callers = new LinkedHashMap<>();
                target.callers().forEach(c -> callers.put(c.service(), c.confidence()));
                result = impactAnalyzer.analyzeEndpoint(graph.dependencies, changed.name(), callers, effectiveDepth);
            }
        } else {
            if (requested != null) {
                warnings.add(NO_ENDPOINT_DATA_WARNING);
            }
            // Kenarı olmayan servisin değişikliği kimseyi etkilemez; analizci grafta olmayan servisi reddeder.
            result = graph.hasEdges(changed.name())
                    ? impactAnalyzer.analyze(graph.dependencies, changed.name(), effectiveDepth)
                    : new ImpactResult(changed.name(), effectiveDepth, List.of(), false);
        }

        List<ImpactedItem> impacted = new ArrayList<>();
        List<ServiceNode> impactedNodes = new ArrayList<>();
        warnings.addAll(graph.riskWarnings(changed.name()));

        int certain = 0;
        for (ImpactedService i : result.impacted()) {
            ServiceNode node = graph.node(i.service());
            impacted.add(new ImpactedItem(i.service(), i.distance(), i.strength(), i.impactClass(), i.path(),
                    node.team(), node.domain(), node.contact(), node.tier()));
            impactedNodes.add(node);
            warnings.addAll(graph.riskWarnings(i.service()));
            if (i.impactClass() == EdgeClass.KESIN) {
                certain++;
            }
        }

        Map<String, TeamBuilder> teams = groupByTeam(impactedNodes);
        RiskAssessment risk = graph.risks.get(changed.name());
        ServiceMetrics metrics = graph.metrics.get(changed.name());
        ImpactSummary summary = new ImpactSummary(
                risk == null ? null : score(risk.riskScore()),
                risk == null ? null : risk.riskLevel(),
                certain, impacted.size() - certain, teams.size(), result.truncated(),
                metrics != null && metrics.spofCandidate(), metrics != null && metrics.inCycle());

        List<TeamGroup> teamGroups = new ArrayList<>();
        teams.forEach((team, b) -> teamGroups.add(new TeamGroup(team, b.contact, List.copyOf(b.services))));

        return new ImpactResponse(changed.name(), requested, effectiveDepth, granularity,
                summary, impacted, teamGroups, breakdown(risk), List.copyOf(warnings), now());
    }

    /** {@code "get /a/{accountId}/"} → {@code "GET /a/{id}"}; biçim dışı değer 400. */
    private static String normalizeEndpoint(String endpoint) {
        Matcher m = ENDPOINT_PARAM.matcher(endpoint.trim());
        if (!m.matches()) {
            throw ApiException.invalidParameter("Gecersiz endpoint: " + endpoint,
                    "endpoint \"METOT /yol\" biçiminde olmalı, örn. GET /orders/{id}");
        }
        return m.group(1).toUpperCase(Locale.ROOT) + " " + EndpointNormalizer.normalizePath(m.group(2));
    }

    /**
     * Servisin endpoint'i yoksa 404. İpucundaki en yakın endpoint: önce aynı metot, sonra en uzun ortak yol
     * öneki (eksik yazılmış alt yol), sonra en küçük düzenleme mesafesi (yazım hatası).
     */
    private static EndpointNode findEndpoint(List<EndpointNode> endpoints, String service, String requested) {
        String method = requested.substring(0, requested.indexOf(' '));
        String path = requested.substring(requested.indexOf(' ') + 1);
        for (EndpointNode e : endpoints) {
            if (e.method().equals(method) && e.path().equals(path)) {
                return e;
            }
        }
        EndpointNode nearest = endpoints.stream().min(Comparator
                .comparingInt((EndpointNode e) -> e.method().equals(method) ? 0 : 1)
                .thenComparingInt(e -> -commonPrefix(path, e.path()))
                .thenComparingInt(e -> editDistance(path, e.path()))).orElseThrow();
        throw ApiException.endpointNotFound("Endpoint bulunamadi: " + service + " " + requested,
                "En yakın endpoint: " + nearest.method() + " " + nearest.path());
    }

    private static int commonPrefix(String a, String b) {
        int i = 0;
        while (i < Math.min(a.length(), b.length()) && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    public List<ServiceSummary> services() {
        Snapshot graph = load();
        List<ServiceSummary> result = new ArrayList<>();
        for (ServiceNode s : graph.services.values()) {
            RiskAssessment risk = graph.risks.get(s.name());
            result.add(new ServiceSummary(s.name(), s.team(), s.domain(), s.tier(), s.external(),
                    risk == null ? null : score(risk.riskScore()), risk == null ? null : risk.riskLevel()));
        }
        return result;
    }

    public ServiceDetail service(String name) {
        Snapshot graph = load();
        ServiceNode s = graph.require(name);
        RiskAssessment risk = graph.risks.get(s.name());

        List<DependencyLink> dependsOn = links(graph.dependencies, d -> d.from().equals(s.name()), DerivedDependency::to);
        List<DependencyLink> dependents = links(graph.dependencies, d -> d.to().equals(s.name()), DerivedDependency::from);
        List<EndpointView> endpoints = reader.endpoints(s.name()).stream()
                .map(e -> new EndpointView(e.method(), e.path(), e.callerNames())).toList();
        TopicLinks topics = reader.topics(s.name());
        CallMetricsSummary metrics = CallMetricsSummary.of(reader.incomingCalls(s.name()));

        return new ServiceDetail(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external(),
                risk == null ? null : score(risk.riskScore()), risk == null ? null : risk.riskLevel(),
                dependsOn, dependents, endpoints, new TopicView(topics.publishes(), topics.consumes()),
                new CallMetricsView(metrics.callCount(), metrics.errorRate(), metrics.p95Ms()));
    }

    /**
     * Harita: servisler ve {@code DEPENDS_ON} kenarları. Parametreler grafa bakmadan önce denetlenir.
     *
     * @param minConfidence bu değerin altındaki kenarlar gizlenir; düğümler kalır
     * @param includeExternal false ise dış sistemler ve onlara değen kenarlar çıkar
     */
    public GraphResponse graph(String view, Integer minConfidence, Boolean includeExternal) {
        if (view != null && !VIEW_DEPENDENCIES.equals(view)) {
            if (VIEW_FULL.equals(view)) {
                throw ApiException.invalidParameter("Desteklenmeyen gorunum: " + view,
                        "view=full MVP'de desteklenmiyor; view=dependencies kullanın");
            }
            throw ApiException.invalidParameter("Gecersiz gorunum: " + view, "view yalnızca dependencies olabilir");
        }
        int min = minConfidence == null ? MIN_CONFIDENCE : minConfidence;
        if (min < MIN_CONFIDENCE || min > MAX_CONFIDENCE) {
            throw invalidMinConfidence(String.valueOf(minConfidence));
        }
        boolean external = includeExternal == null || includeExternal;

        Snapshot graph = load();
        Map<String, CallEdge> calls = callEdges();
        List<GraphNodeView> nodes = new ArrayList<>();
        Set<String> shown = new HashSet<>();
        for (ServiceNode s : graph.services.values()) {
            if (external || !s.external()) {
                nodes.add(nodeView(s, graph));
                shown.add(s.name());
            }
        }
        List<GraphEdgeView> edges = graph.dependencies.stream()
                .filter(d -> d.confidence() >= min && shown.contains(d.from()) && shown.contains(d.to()))
                .sorted(EDGE_ORDER)
                .map(d -> edgeView(d, calls))
                .toList();
        return new GraphResponse(nodes, edges, now());
    }

    /** Tüm servisler; skor azalan, eşitlikte servis adı. Sıralama gösterilen (yuvarlanmış) skora göredir. */
    public List<CriticalityRow> criticality() {
        Snapshot graph = load();
        List<ServiceNode> services = new ArrayList<>(graph.services.values());
        services.sort(Comparator.comparingDouble((ServiceNode s) -> -score(graph.risks.get(s.name()).riskScore()))
                .thenComparing(ServiceNode::name));
        List<CriticalityRow> rows = new ArrayList<>();
        for (ServiceNode s : services) {
            RiskAssessment risk = graph.risks.get(s.name());
            ServiceMetrics m = graph.metrics.get(s.name());
            rows.add(new CriticalityRow(rows.size() + 1, s.name(), score(risk.riskScore()), risk.riskLevel(),
                    m.certainImpact(), m.potentialImpact(), m.fanIn(), m.fanOut(), raw(m.betweenness()),
                    m.callVolume(), m.spofCandidate(), m.inCycle(), s.team(), s.tier(), s.external()));
        }
        return rows;
    }

    /** Boyutu 1'den büyük SCC'ler (potansiyel kenarlar dahil) ve üyeleri arasındaki kenarlar; yoksa boş liste. */
    public List<CycleView> cycles() {
        Snapshot graph = load();
        if (graph.cycles.isEmpty()) {
            return List.of();
        }
        Map<String, CallEdge> calls = callEdges();
        List<CycleView> result = new ArrayList<>();
        for (List<String> members : graph.cycles) {
            Set<String> set = new HashSet<>(members);
            List<GraphEdgeView> edges = graph.dependencies.stream()
                    .filter(d -> set.contains(d.from()) && set.contains(d.to()))
                    .sorted(EDGE_ORDER)
                    .map(d -> edgeView(d, calls))
                    .toList();
            result.add(new CycleView(result.size() + 1, members, edges));
        }
        return result;
    }

    /**
     * Ekipler; gruplama {@code /impact} {@code teams[]} ile aynı kuraldır. Ekip adına göre sıralı.
     *
     * @param team verilirse yalnızca bu adlı ekip (tam eşleşme); bilinmeyen ekip boş liste verir
     */
    public List<TeamView> teams(String team) {
        Snapshot graph = load();
        List<TeamView> result = new ArrayList<>();
        groupByTeam(graph.services.values()).forEach((name, b) -> {
            if (team == null || team.equals(name)) {
                result.add(new TeamView(name, b.contact, List.copyOf(b.domains), b.services.stream().sorted().toList()));
            }
        });
        result.sort(Comparator.comparing(TeamView::team, Comparator.nullsLast(Comparator.naturalOrder())));
        return result;
    }

    private static final Comparator<DerivedDependency> EDGE_ORDER =
            Comparator.comparing(DerivedDependency::from).thenComparing(DerivedDependency::to);

    private Map<String, CallEdge> callEdges() {
        Map<String, CallEdge> calls = new HashMap<>();
        reader.callEdges().forEach(c -> calls.put(edgeId(c.from(), c.to()), c));
        return calls;
    }

    private static GraphNodeView nodeView(ServiceNode s, Snapshot graph) {
        RiskAssessment risk = graph.risks.get(s.name());
        ServiceMetrics m = graph.metrics.get(s.name());
        return new GraphNodeView(s.name(), NODE_TYPE_SERVICE, s.name(), s.team(), s.domain(), s.tier(), s.external(),
                score(risk.riskScore()), risk.riskLevel(), m.inCycle(), m.spofCandidate());
    }

    /** Metrikler yalnızca CALLS tipinde alttaki CALLS kenarından; mesaj sayısı çağrı hacmi sayılmaz. */
    private static GraphEdgeView edgeView(DerivedDependency d, Map<String, CallEdge> calls) {
        String id = edgeId(d.from(), d.to());
        boolean isCall = d.type() == RelationType.CALLS;
        CallEdge call = isCall ? calls.get(id) : null;
        return new GraphEdgeView(id, d.from(), d.to(), d.type().name(), isCall ? null : d.via(),
                d.sources().stream().map(Enum::name).toList(), d.confidence(), d.edgeClass(),
                call == null ? null : call.metrics().callCount(),
                call == null ? null : call.metrics().errorRate(),
                call == null ? null : call.metrics().p95Millis(),
                call == null ? null : call.lastSeen());
    }

    private static String edgeId(String from, String to) {
        return from + "->" + to;
    }

    /** Aynı ekip tek grupta; iletişim ekibin ilk servisinden. {@code /impact} ve {@code /teams} ortak kullanır. */
    private static Map<String, TeamBuilder> groupByTeam(Iterable<ServiceNode> nodes) {
        Map<String, TeamBuilder> teams = new LinkedHashMap<>();
        for (ServiceNode node : nodes) {
            teams.computeIfAbsent(node.team(), t -> new TeamBuilder()).add(node);
        }
        return teams;
    }

    /** Neo4j'de hiç Service düğümü yoksa graf hazır değildir; bellekteki bir bayrağa bakılmaz. */
    private Snapshot load() {
        List<ServiceNode> services = reader.services();
        if (services.isEmpty()) {
            throw ApiException.graphNotReady("Grafta henüz servis yok",
                    "İlk veri toplama turunun Neo4j'ye yazılmasını bekleyin; toplama loglarını kontrol edin");
        }
        List<DerivedDependency> dependencies = reader.dependencies();
        GraphMetrics metrics = metricsCalculator.calculate(services.stream().map(ServiceNode::name).toList(),
                dependencies, reader.callVolumes());
        Map<String, Integer> tiers = new HashMap<>();
        services.stream().filter(s -> s.tier() != null).forEach(s -> tiers.put(s.name(), s.tier()));
        List<RiskAssessment> risks = riskScorer.score(metrics, tiers);
        return new Snapshot(services, dependencies, metrics, risks);
    }

    private static List<DependencyLink> links(List<DerivedDependency> dependencies,
            Predicate<DerivedDependency> filter, Function<DerivedDependency, String> otherEnd) {
        return dependencies.stream().filter(filter).sorted(Comparator.comparing(otherEnd))
                .map(d -> new DependencyLink(otherEnd.apply(d), d.type().name(), d.confidence(), d.edgeClass(),
                        d.sources().stream().map(Enum::name).toList(), d.via()))
                .toList();
    }

    private static List<RiskFactorView> breakdown(RiskAssessment risk) {
        if (risk == null) {
            return List.of();
        }
        return risk.riskBreakdown().stream()
                .map(f -> new RiskFactorView(f.factor(), f.name(), raw(f.raw()), f.weight(), score(f.points())))
                .toList();
    }

    ApiException invalidDepth(String value) {
        return ApiException.invalidParameter("Gecersiz derinlik: " + value,
                "depth " + MIN_DEPTH + " ile " + maxDepth + " arasında bir tam sayı olmalı");
    }

    static ApiException invalidMinConfidence(String value) {
        return ApiException.invalidParameter("Gecersiz minConfidence: " + value,
                "minConfidence " + MIN_CONFIDENCE + " ile " + MAX_CONFIDENCE + " arasında bir tam sayı olmalı");
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    /** Skor ve puan gösterimi. */
    private static double score(double value) {
        return round(value, SCORE_DECIMALS);
    }

    /** Ham değer gösterimi (faktör ham değerleri, betweenness). */
    private static double raw(double value) {
        return round(value, RAW_DECIMALS);
    }

    private static double round(double value, int decimals) {
        double scale = Math.pow(10, decimals);
        return Math.round(value * scale) / scale;
    }

    private static int editDistance(String a, String b) {
        int[] previous = new int[b.length() + 1];
        int[] current = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous;
            previous = current;
            current = swap;
        }
        return previous[b.length()];
    }

    private static final class TeamBuilder {
        private String contact;
        private final List<String> services = new ArrayList<>();
        private final Set<String> domains = new TreeSet<>();

        void add(ServiceNode node) {
            if (contact == null) {
                contact = node.contact();
            }
            services.add(node.name());
            if (node.domain() != null) {
                domains.add(node.domain());
            }
        }
    }

    /** Bir isteğin okuduğu graf ve üzerinde hesaplanan ölçümler. */
    private static final class Snapshot {
        private final Map<String, ServiceNode> services = new LinkedHashMap<>();
        private final List<DerivedDependency> dependencies;
        private final Map<String, ServiceMetrics> metrics = new HashMap<>();
        private final Map<String, RiskAssessment> risks = new HashMap<>();
        private final List<List<String>> cycles;

        Snapshot(List<ServiceNode> services, List<DerivedDependency> dependencies, GraphMetrics metrics,
                List<RiskAssessment> risks) {
            services.forEach(s -> this.services.put(s.name(), s));
            this.dependencies = dependencies;
            metrics.services().forEach(m -> this.metrics.put(m.service(), m));
            this.cycles = metrics.cycles();
            risks.forEach(r -> this.risks.put(r.service(), r));
        }

        boolean hasEdges(String name) {
            return dependencies.stream().anyMatch(d -> d.from().equals(name) || d.to().equals(name));
        }

        ServiceNode require(String name) {
            ServiceNode node = services.get(name);
            if (node == null) {
                throw ApiException.serviceNotFound("Servis bulunamadi: " + name, suggestion(name));
            }
            return node;
        }

        /** DEPENDS_ON kenarının ucu her zaman bir Service düğümüdür; yine de eksikse yalnızca ad döner. */
        ServiceNode node(String name) {
            ServiceNode node = services.get(name);
            return node != null ? node : new ServiceNode(name, null, null, null, null, false);
        }

        List<String> riskWarnings(String service) {
            RiskAssessment risk = risks.get(service);
            return risk == null ? List.of() : risk.warnings();
        }

        private String suggestion(String name) {
            String query = name.toLowerCase(Locale.ROOT);
            String best = null;
            int bestDistance = Integer.MAX_VALUE;
            for (String candidate : services.keySet()) {
                int distance = editDistance(query, candidate.toLowerCase(Locale.ROOT));
                if (distance < bestDistance) {
                    best = candidate;
                    bestDistance = distance;
                }
            }
            return bestDistance <= MAX_SUGGESTION_DISTANCE
                    ? "Benzer servis: " + best
                    : "Servis listesi için GET /api/v1/services";
        }
    }
}
