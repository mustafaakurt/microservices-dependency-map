package com.depmap.testsupport;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.catalog.CatalogAdapter;
import com.depmap.graph.EndpointNode;
import com.depmap.graph.GraphReader;
import com.depmap.graph.ServiceNode;
import com.depmap.graph.TopicLinks;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Sahte {@link GraphReader}'ı test ortamının verisiyle doldurur: servisler {@code config/services.yaml},
 * bağımlılıklar {@code config/ground-truth.yaml}. Metrik, endpoint ve topic değerleri test verisidir.
 */
public final class GroundTruthReader {

    public static final Path SERVICES_YAML = Path.of("..", "config", "services.yaml");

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
