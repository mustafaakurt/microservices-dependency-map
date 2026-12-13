package com.depmap.api;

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
import com.depmap.api.dto.DependencyLink;
import com.depmap.api.dto.EndpointView;
import com.depmap.api.dto.ImpactResponse;
import com.depmap.api.dto.ImpactSummary;
import com.depmap.api.dto.ImpactedItem;
import com.depmap.api.dto.RiskFactorView;
import com.depmap.api.dto.ServiceDetail;
import com.depmap.api.dto.ServiceSummary;
import com.depmap.api.dto.TeamGroup;
import com.depmap.api.dto.TopicView;
import com.depmap.graph.GraphReader;
import com.depmap.graph.ServiceNode;
import com.depmap.graph.TopicLinks;
import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Grafı okur, analiz çekirdeğini (etki, graf ölçümleri, risk) çalıştırır ve API yanıtlarını kurar.
 * Her istek grafı Neo4j'den yeniden okur; bellekte durum tutulmaz, böylece yeniden başlatma sonrası da
 * Neo4j'deki veri geçerlidir.
 *
 * <p>Risk, servis bağımlılık grafının ({@code DEPENDS_ON}) servisleri için hesaplanır; hiç bağımlılık
 * kenarı olmayan servisin risk alanları null döner.
 */
public class AnalysisService {

    // API sözleşmesi bölüm 1: derinlik 1-10.
    static final int MIN_DEPTH = 1;
    static final int MAX_DEPTH = 10;

    static final String ENDPOINT_FALLBACK_WARNING = "endpoint seviyesi analiz henüz yok, servis seviyesine düşüldü";

    // Benzer servis önerisi için en fazla düzenleme mesafesi (yazım hatası ölçeği).
    private static final int MAX_SUGGESTION_DISTANCE = 2;

    private final GraphReader reader;
    private final ImpactAnalyzer impactAnalyzer;
    private final GraphMetricsCalculator metricsCalculator;
    private final RiskScorer riskScorer;
    private final int defaultDepth;
    private final Clock clock;

    public AnalysisService(GraphReader reader, ImpactAnalyzer impactAnalyzer, GraphMetricsCalculator metricsCalculator,
            RiskScorer riskScorer, int defaultDepth, Clock clock) {
        this.reader = Objects.requireNonNull(reader, "reader");
        this.impactAnalyzer = Objects.requireNonNull(impactAnalyzer, "impactAnalyzer");
        this.metricsCalculator = Objects.requireNonNull(metricsCalculator, "metricsCalculator");
        this.riskScorer = Objects.requireNonNull(riskScorer, "riskScorer");
        this.defaultDepth = defaultDepth;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public ImpactResponse impact(String service, String endpoint, Integer depth) {
        if (service == null || service.isBlank()) {
            throw ApiException.invalidParameter("Zorunlu parametre eksik: service",
                    "Değişen servisin adını verin, örn. /api/v1/impact?service=<ad>");
        }
        int effectiveDepth = depth == null ? defaultDepth : depth;
        if (effectiveDepth < MIN_DEPTH || effectiveDepth > MAX_DEPTH) {
            throw invalidDepth(String.valueOf(depth));
        }

        Snapshot graph = load();
        ServiceNode changed = graph.require(service);
        ImpactResult result = impactAnalyzer.analyze(graph.dependencies, changed.name(), effectiveDepth);

        List<ImpactedItem> impacted = new ArrayList<>();
        Map<String, TeamBuilder> teams = new LinkedHashMap<>();
        Set<String> warnings = new LinkedHashSet<>();
        boolean endpointRequested = endpoint != null && !endpoint.isBlank();
        if (endpointRequested) {
            warnings.add(ENDPOINT_FALLBACK_WARNING);
        }
        warnings.addAll(graph.riskWarnings(changed.name()));

        int certain = 0;
        for (ImpactedService i : result.impacted()) {
            ServiceNode node = graph.node(i.service());
            impacted.add(new ImpactedItem(i.service(), i.distance(), i.strength(), i.impactClass(), i.path(),
                    node.team(), node.domain(), node.contact(), node.tier()));
            teams.computeIfAbsent(node.team(), t -> new TeamBuilder()).add(node);
            warnings.addAll(graph.riskWarnings(i.service()));
            if (i.impactClass() == EdgeClass.KESIN) {
                certain++;
            }
        }

        RiskAssessment risk = graph.risks.get(changed.name());
        ServiceMetrics metrics = graph.metrics.get(changed.name());
        ImpactSummary summary = new ImpactSummary(
                risk == null ? null : round(risk.riskScore(), 1),
                risk == null ? null : risk.riskLevel(),
                certain, impacted.size() - certain, teams.size(), result.truncated(),
                metrics != null && metrics.spofCandidate(), metrics != null && metrics.inCycle());

        List<TeamGroup> teamGroups = new ArrayList<>();
        teams.forEach((team, b) -> teamGroups.add(new TeamGroup(team, b.contact, List.copyOf(b.services))));

        return new ImpactResponse(changed.name(), endpointRequested ? endpoint : null, effectiveDepth, "SERVICE",
                summary, impacted, teamGroups, breakdown(risk), List.copyOf(warnings), now());
    }

    public List<ServiceSummary> services() {
        Snapshot graph = load();
        List<ServiceSummary> result = new ArrayList<>();
        for (ServiceNode s : graph.services.values()) {
            RiskAssessment risk = graph.risks.get(s.name());
            result.add(new ServiceSummary(s.name(), s.team(), s.domain(), s.tier(), s.external(),
                    risk == null ? null : round(risk.riskScore(), 1), risk == null ? null : risk.riskLevel()));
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
                .map(e -> new EndpointView(e.method(), e.path(), e.callers())).toList();
        TopicLinks topics = reader.topics(s.name());
        CallMetricsSummary metrics = CallMetricsSummary.of(reader.incomingCalls(s.name()));

        return new ServiceDetail(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external(),
                risk == null ? null : round(risk.riskScore(), 1), risk == null ? null : risk.riskLevel(),
                dependsOn, dependents, endpoints, new TopicView(topics.publishes(), topics.consumes()),
                new CallMetricsView(metrics.callCount(), metrics.errorRate(), metrics.p95Ms()));
    }

    /** Neo4j'de hiç Service düğümü yoksa graf hazır değildir; bellekteki bir bayrağa bakılmaz. */
    private Snapshot load() {
        List<ServiceNode> services = reader.services();
        if (services.isEmpty()) {
            throw ApiException.graphNotReady("Grafta henüz servis yok",
                    "İlk veri toplama turunun Neo4j'ye yazılmasını bekleyin; toplama loglarını kontrol edin");
        }
        List<DerivedDependency> dependencies = reader.dependencies();
        GraphMetrics metrics = metricsCalculator.calculate(dependencies, reader.callVolumes());
        Map<String, Integer> tiers = new HashMap<>();
        services.stream().filter(s -> s.tier() != null).forEach(s -> tiers.put(s.name(), s.tier()));
        List<RiskAssessment> risks = riskScorer.score(metrics, tiers);
        return new Snapshot(services, dependencies, metrics.services(), risks);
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
                .map(f -> new RiskFactorView(f.factor(), f.name(), round(f.raw(), 2), f.weight(), round(f.points(), 1)))
                .toList();
    }

    static ApiException invalidDepth(String value) {
        return ApiException.invalidParameter("Gecersiz derinlik: " + value,
                "depth " + MIN_DEPTH + " ile " + MAX_DEPTH + " arasında bir tam sayı olmalı");
    }

    private Instant now() {
        return Instant.now(clock).truncatedTo(ChronoUnit.SECONDS);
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

        void add(ServiceNode node) {
            if (contact == null) {
                contact = node.contact();
            }
            services.add(node.name());
        }
    }

    /** Bir isteğin okuduğu graf ve üzerinde hesaplanan ölçümler. */
    private static final class Snapshot {
        private final Map<String, ServiceNode> services = new LinkedHashMap<>();
        private final List<DerivedDependency> dependencies;
        private final Map<String, ServiceMetrics> metrics = new HashMap<>();
        private final Map<String, RiskAssessment> risks = new HashMap<>();

        Snapshot(List<ServiceNode> services, List<DerivedDependency> dependencies, List<ServiceMetrics> metrics,
                List<RiskAssessment> risks) {
            services.forEach(s -> this.services.put(s.name(), s));
            this.dependencies = dependencies;
            metrics.forEach(m -> this.metrics.put(m.service(), m));
            risks.forEach(r -> this.risks.put(r.service(), r));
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
