package com.depmap.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

import org.jgrapht.Graph;
import org.jgrapht.alg.connectivity.KosarajuStrongConnectivityInspector;
import org.jgrapht.alg.scoring.BetweennessCentrality;
import org.jgrapht.graph.DefaultDirectedGraph;
import org.jgrapht.graph.DefaultEdge;

import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;

/**
 * Servis grafının yapısal ölçümleri (Analiz Kuralları bölüm 4 ve 6). Saf fonksiyondur; graf ve çağrı
 * hacmi tablosu girdi olarak verilir.
 *
 * <p>İki ayrı graf kurulur: SCC, potansiyel kenarlar dahil tüm {@code DEPENDS_ON} kenarlarıyla
 * (döngü yalnızca potansiyel bir kenarla kapansa da raporlanmalı); fan-in, fan-out ve betweenness
 * yalnızca kesin kenarlarla, çünkü potansiyel kenarlar risk skoruna etki alanı faktöründe zaten girer.
 */
public class GraphMetricsCalculator {

    private final double spofImpactRatio;
    private final int depth;
    private final ImpactAnalyzer impactAnalyzer;

    public GraphMetricsCalculator(int certainThreshold, double spofImpactRatio, int depth) {
        if (depth < 1) {
            throw new IllegalArgumentException("derinlik en az 1 olmalı: " + depth);
        }
        this.spofImpactRatio = spofImpactRatio;
        this.depth = depth;
        this.impactAnalyzer = new ImpactAnalyzer(certainThreshold);
    }

    /**
     * @param callVolumes servis başına gelen CALLS kenarlarının callCount toplamı; grafta olmayan
     *     servisler yok sayılır, tabloda olmayan servis için 0
     */
    public GraphMetrics calculate(Collection<DerivedDependency> dependencies, Map<String, Long> callVolumes) {
        Objects.requireNonNull(dependencies, "dependencies");
        Objects.requireNonNull(callVolumes, "callVolumes");

        Set<String> services = new TreeSet<>();
        for (DerivedDependency d : dependencies) {
            services.add(d.from());
            services.add(d.to());
        }
        Graph<String, DefaultEdge> all = graphOf(services, dependencies, false);
        Graph<String, DefaultEdge> certain = graphOf(services, dependencies, true);

        List<List<String>> cycles = cycles(all);
        Set<String> cycleMembers = new HashSet<>();
        cycles.forEach(cycleMembers::addAll);

        Map<String, Double> betweenness = new BetweennessCentrality<>(certain, false).getScores();
        int others = services.size() - 1;

        List<ServiceMetrics> metrics = new ArrayList<>(services.size());
        for (String service : services) {
            ImpactResult impact = impactAnalyzer.analyze(dependencies, service, depth);
            int certainImpact = (int) impact.impacted().stream()
                    .filter(i -> i.impactClass() == EdgeClass.KESIN).count();
            int potentialImpact = impact.impacted().size() - certainImpact;
            boolean spof = others > 0 && (double) certainImpact / others >= spofImpactRatio;
            metrics.add(new ServiceMetrics(service,
                    certain.inDegreeOf(service),
                    certain.outDegreeOf(service),
                    betweenness.getOrDefault(service, 0.0),
                    callVolumes.getOrDefault(service, 0L),
                    certainImpact,
                    potentialImpact,
                    cycleMembers.contains(service),
                    spof));
        }
        return new GraphMetrics(metrics, cycles);
    }

    /** Kenar yönü bağımlılık yönüdür: {@code from} → {@code to}. */
    private static Graph<String, DefaultEdge> graphOf(Set<String> services,
            Collection<DerivedDependency> dependencies, boolean certainOnly) {
        Graph<String, DefaultEdge> graph = new DefaultDirectedGraph<>(DefaultEdge.class);
        services.forEach(graph::addVertex);
        for (DerivedDependency d : dependencies) {
            if (!certainOnly || d.edgeClass() == EdgeClass.KESIN) {
                graph.addEdge(d.from(), d.to());
            }
        }
        return graph;
    }

    /** Boyutu 1'den büyük SCC'ler; üyeler ve döngüler alfabetik. */
    private static List<List<String>> cycles(Graph<String, DefaultEdge> graph) {
        List<List<String>> cycles = new ArrayList<>();
        for (Set<String> component : new KosarajuStrongConnectivityInspector<>(graph).stronglyConnectedSets()) {
            if (component.size() > 1) {
                cycles.add(List.copyOf(new TreeSet<>(component)));
            }
        }
        cycles.sort(Comparator.comparing(c -> c.get(0)));
        return cycles;
    }
}
