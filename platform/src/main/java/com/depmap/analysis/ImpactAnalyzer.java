package com.depmap.analysis;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import com.depmap.merge.DerivedDependency;
import com.depmap.merge.EdgeClass;

/**
 * Etki analizi (Analiz Kuralları bölüm 3): değişen servise {@code DEPENDS_ON} zinciriyle ulaşan
 * servisleri mesafe, güç ve sınıfla bulur. Saf fonksiyondur; graf girdi olarak verilir.
 *
 * <p>Güç, derinlik sınırı içindeki yollar arasında en zayıf halkası en yüksek olanın gücüdür.
 * Katman katman hesaplanır: k. katman en çok k kenarlı yolları kapsar. Bir servisin kaydı yalnızca
 * daha güçlü bir yol bulununca değişir; döngüden geçen bir yol, döngüsüz kısa halinden güçlü
 * olamayacağı için döngü kayda girmez ve analiz sonlanır.
 */
public class ImpactAnalyzer {

    private static final Comparator<List<String>> PATH_ORDER = (a, b) -> {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int c = a.get(i).compareTo(b.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(a.size(), b.size());
    };

    private final int certainThreshold;

    public ImpactAnalyzer(int certainThreshold) {
        this.certainThreshold = certainThreshold;
    }

    public ImpactResult analyze(Collection<DerivedDependency> dependencies, String changed, int depth) {
        Objects.requireNonNull(dependencies, "dependencies");
        return run(dependencies.stream().map(Link::of).toList(), changed, depth);
    }

    /**
     * Endpoint seviyesi etki (Analiz Kuralları bölüm 3 kural 6): grafın kopyasında değişen servise gelen
     * kenarlar çıkarılır, yerine endpoint'i çağıranlardan {@code CALLS_ENDPOINT} güveniyle kenar konur ve
     * aynı analiz çalışır. Doğrudan etkilenenler yalnızca çağıranlardır; ilk halkanın gücü çağrı kenarının
     * güvenidir.
     *
     * @param callers endpoint'i çağıran servis → {@code CALLS_ENDPOINT} güveni; boş olamaz
     */
    public ImpactResult analyzeEndpoint(Collection<DerivedDependency> dependencies, String changed,
            Map<String, Integer> callers, int depth) {
        Objects.requireNonNull(dependencies, "dependencies");
        Objects.requireNonNull(changed, "changed");
        Objects.requireNonNull(callers, "callers");
        if (callers.isEmpty()) {
            throw new IllegalArgumentException("endpoint'i çağıran servis yok: " + changed);
        }
        List<Link> links = new ArrayList<>();
        dependencies.stream().filter(d -> !d.to().equals(changed)).map(Link::of).forEach(links::add);
        callers.forEach((caller, confidence) -> {
            if (!caller.equals(changed)) {
                links.add(new Link(caller, changed, confidence));
            }
        });
        return run(links, changed, depth);
    }

    private ImpactResult run(List<Link> links, String changed, int depth) {
        Objects.requireNonNull(changed, "changed");
        if (depth < 1) {
            throw new IllegalArgumentException("derinlik en az 1 olmalı: " + depth);
        }
        Map<String, List<Link>> dependents = new TreeMap<>();
        Set<String> services = new HashSet<>();
        for (Link d : links) {
            dependents.computeIfAbsent(d.to(), k -> new ArrayList<>()).add(d);
            services.add(d.from());
            services.add(d.to());
        }
        if (!services.contains(changed)) {
            throw new IllegalArgumentException("grafta olmayan servis: " + changed);
        }

        Map<String, Integer> distances = shortestDistances(dependents, changed, depth);
        Map<String, Best> strongest = strongestPaths(dependents, changed, depth);

        List<ImpactedService> impacted = new ArrayList<>();
        for (Map.Entry<String, Integer> e : distances.entrySet()) {
            String service = e.getKey();
            if (service.equals(changed)) {
                continue;
            }
            Best best = strongest.get(service);
            EdgeClass impactClass = best.strength >= certainThreshold ? EdgeClass.KESIN : EdgeClass.POTANSIYEL;
            impacted.add(new ImpactedService(service, e.getValue(), best.strength, impactClass, best.path));
        }
        impacted.sort(Comparator.comparingInt(ImpactedService::distance).thenComparing(ImpactedService::service));

        return new ImpactResult(changed, depth, impacted, truncated(dependents, distances));
    }

    /** Ters yönde katmanlı BFS; değişen servis 0 uzaklıktadır. */
    private static Map<String, Integer> shortestDistances(Map<String, List<Link>> dependents,
            String changed, int depth) {
        Map<String, Integer> distances = new TreeMap<>();
        distances.put(changed, 0);
        List<String> frontier = List.of(changed);
        for (int layer = 1; layer <= depth && !frontier.isEmpty(); layer++) {
            List<String> next = new ArrayList<>();
            for (String service : frontier) {
                for (Link d : dependents.getOrDefault(service, List.of())) {
                    if (!distances.containsKey(d.from())) {
                        distances.put(d.from(), layer);
                        next.add(d.from());
                    }
                }
            }
            frontier = next;
        }
        return distances;
    }

    /**
     * Her katmanda yalnızca bir önceki katmanın kayıtlarından genişler; böylece k. katmandaki yol en
     * çok k kenarlıdır. Eşit güçte kısa yol, eşit uzunlukta alfabetik küçük yol kalır.
     */
    private static Map<String, Best> strongestPaths(Map<String, List<Link>> dependents,
            String changed, int depth) {
        Map<String, Best> best = new TreeMap<>();
        // Değişen servisin kendisi zincirde halka değildir; min() hesabında etkisiz kalsın.
        best.put(changed, new Best(Integer.MAX_VALUE, List.of(changed)));
        for (int layer = 1; layer <= depth; layer++) {
            Map<String, Best> next = new TreeMap<>(best);
            boolean improved = false;
            for (Map.Entry<String, Best> e : best.entrySet()) {
                for (Link d : dependents.getOrDefault(e.getKey(), List.of())) {
                    String service = d.from();
                    if (service.equals(changed)) {
                        continue;
                    }
                    int strength = Math.min(e.getValue().strength, d.confidence());
                    List<String> path = new ArrayList<>(e.getValue().path.size() + 1);
                    path.add(service);
                    path.addAll(e.getValue().path);
                    Best current = next.get(service);
                    if (current == null || strength > current.strength
                            || (strength == current.strength && path.size() == current.path.size()
                                    && PATH_ORDER.compare(path, current.path) < 0)) {
                        next.put(service, new Best(strength, List.copyOf(path)));
                        improved = true;
                    }
                }
            }
            best = next;
            if (!improved) {
                break;
            }
        }
        return best;
    }

    /** Derinlik sınırına ulaşılan servislerden listeye girmemiş bir servise kenar varsa true. */
    private static boolean truncated(Map<String, List<Link>> dependents, Map<String, Integer> distances) {
        for (String service : distances.keySet()) {
            for (Link d : dependents.getOrDefault(service, List.of())) {
                if (!distances.containsKey(d.from())) {
                    return true;
                }
            }
        }
        return false;
    }

    private record Best(int strength, List<String> path) {
    }

    /** Analizin kullandığı tek bilgi: kim kime bağımlı ve ne güvenle. */
    private record Link(String from, String to, int confidence) {
        static Link of(DerivedDependency d) {
            return new Link(d.from(), d.to(), d.confidence());
        }
    }
}
