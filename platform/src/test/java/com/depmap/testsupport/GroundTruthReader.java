package com.depmap.testsupport;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.graph.CallEdge;
import com.depmap.graph.EndpointNode;
import com.depmap.graph.GraphReader;
import com.depmap.graph.ServiceNode;
import com.depmap.graph.TopicLinks;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Sahte {@link GraphReader}'ı test ortamının verisiyle doldurur: servisler {@code config/services.yaml},
 * bağımlılıklar {@code config/ground-truth.yaml}. Metrik, endpoint ve topic değerleri test verisidir.
 */
public final class GroundTruthReader {

    public static final Path SERVICES_YAML = Path.of("..", "config", "services.yaml");

    /** Sahte CALLS kenarlarının son trace görülme zamanı. */
    public static final Instant CALLS_LAST_SEEN = Instant.parse("2026-12-13T09:55:00Z");

    private GroundTruthReader() {
    }

    public static List<ServiceNode> services() {
        return new CatalogAdapter(SERVICES_YAML).services().stream()
                .map(s -> new ServiceNode(s.name(), s.team(), s.domain(), s.contact(), s.tier(), s.external()))
                .toList();
    }

    public static void stub(GraphReader reader) {
        stub(reader, services());
    }

    public static void stub(GraphReader reader, List<ServiceNode> services) {
        when(reader.services()).thenReturn(services);
        when(reader.dependencies()).thenReturn(GroundTruthGraph.full());
        when(reader.callVolumes()).thenReturn(Map.of("account", 400L, "customer", 150L));
        // Servisler arası CALLS kenarlarının metrikleri; transfer → notification yalnızca STATIC (#9), ölçüm yok.
        when(reader.callEdges()).thenReturn(List.of(
                new CallEdge("channel-api", "account", new RelationMetrics(100L, 0.01, 50.0), CALLS_LAST_SEEN),
                new CallEdge("transfer", "account", new RelationMetrics(300L, 0.05, 30.0), CALLS_LAST_SEEN),
                new CallEdge("transfer", "notification", RelationMetrics.NONE, null)));
        when(reader.incomingCalls(anyString())).thenReturn(List.of());
        when(reader.incomingCalls("account")).thenReturn(List.of(
                new RelationMetrics(100L, 0.01, 50.0), new RelationMetrics(300L, 0.05, 30.0)));
        when(reader.endpoints(anyString())).thenReturn(List.of());
        when(reader.endpoints("account")).thenReturn(List.of(
                new EndpointNode("GET", "/accounts/{id}", List.of("channel-api", "transfer"))));
        when(reader.topics(anyString())).thenReturn(new TopicLinks(List.of(), List.of()));
        when(reader.topics("transfer")).thenReturn(new TopicLinks(List.of("kafka:transfer.completed"), List.of()));
    }
}
