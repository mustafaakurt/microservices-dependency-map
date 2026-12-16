package com.depmap.testsupport;

import com.depmap.graph.EndpointCaller;
import com.depmap.graph.EndpointNode;
import com.depmap.merge.DerivedDependency;
import java.util.List;
import java.util.Map;

/**
 * Test ortamının endpoint verisi; ground-truth.yaml yalnızca servis seviyesinde olduğu için testbed
 * kaynağından elle çıkarıldı (D4 planında onaylanan tablo):
 *
 * <ul>
 *   <li>Sunulan uçlar: her servisin {@code @RestController} eşlemeleri.</li>
 *   <li>Çağıranlar: Feign istemcileri ({@code transfer}'daki {@code account-service} alias ile {@code account}).</li>
 * </ul>
 *
 * <p>Çağrı kenarının güveni, aynı çağırandan aynı servise giden {@code DEPENDS_ON} kenarının güvenidir:
 * ikisi de aynı kaynaklardan gelir (ör. transfer → notification yalnızca STATIC, #9). ledger ve core-banking
 * HTTP ucu sunmaz; endpoint verileri yoktur.
 */
public final class TestbedEndpoints {

    private static final Map<String, List<Ep>> EXPOSED = Map.of(
            "account", List.of(
                    new Ep("GET", "/accounts/summary", "customer"),
                    new Ep("GET", "/accounts/{id}/balance", "channel-api", "transfer")),
            "customer", List.of(
                    new Ep("GET", "/customers/{id}", "channel-api"),
                    new Ep("GET", "/customers/{id}/status", "account", "fraud")),
            "transfer", List.of(new Ep("POST", "/transfers", "channel-api")),
            "fraud", List.of(new Ep("POST", "/fraud/check", "transfer")),
            "notification", List.of(new Ep("POST", "/notifications", "transfer")),
            "channel-api", List.of(
                    new Ep("GET", "/api/accounts/{id}/balance"),
                    new Ep("GET", "/api/customers/{id}"),
                    new Ep("POST", "/api/transfers")));

    private TestbedEndpoints() {
    }

    /** Servisin endpoint'leri; yola, sonra metoda göre sıralı (GraphReader ile aynı). */
    public static List<EndpointNode> of(String service) {
        List<DerivedDependency> graph = GroundTruthGraph.full();
        return EXPOSED.getOrDefault(service, List.of()).stream()
                .map(ep -> new EndpointNode(ep.method, ep.path, ep.callers.stream()
                        .map(caller -> new EndpointCaller(caller, confidence(graph, caller, service)))
                        .toList()))
                .toList();
    }

    private static int confidence(List<DerivedDependency> graph, String from, String to) {
        return graph.stream().filter(d -> d.from().equals(from) && d.to().equals(to)).findFirst()
                .orElseThrow(() -> new IllegalStateException("ground truth'ta kenar yok: " + from + " -> " + to))
                .confidence();
    }

    private record Ep(String method, String path, List<String> callers) {
        Ep(String method, String path, String... callers) {
            this(method, path, List.of(callers));
        }
    }
}
