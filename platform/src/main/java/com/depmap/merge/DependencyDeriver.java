package com.depmap.merge;

import com.depmap.adapter.NodeKind;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Gözlenen kenarlardan {@code DEPENDS_ON} türetir (Mimari bölüm 3). Saf fonksiyondur; kesin eşiği
 * konfigürasyondan gelir.
 *
 * <p>A {@code CALLS} B ise A → B. A {@code PUBLISHES} T ve B {@code CONSUMES} T ise B → A; bu yolun
 * güveni iki kenarın minimumudur (zincir en zayıf halkası kadar güçlüdür). Bir servis çifti tek
 * kenardır: güven yolların maksimumu, kaynaklar birleşimdir.
 */
public class DependencyDeriver {

    private final int certainThreshold;

    public DependencyDeriver(int certainThreshold) {
        this.certainThreshold = certainThreshold;
    }

    /** Sonuç (from, to) sırasıyla döner. */
    public List<DerivedDependency> derive(Collection<MergedEdge> edges) {
        Objects.requireNonNull(edges, "edges");
        Map<String, List<MergedEdge>> publishers = new TreeMap<>();
        Map<String, List<MergedEdge>> consumers = new TreeMap<>();
        Map<Pair, Accumulator> pairs = new TreeMap<>();

        for (MergedEdge edge : edges) {
            switch (edge.type()) {
                case CALLS:
                    if (edge.from().kind() == NodeKind.SERVICE && edge.to().kind() == NodeKind.SERVICE) {
                        accumulator(pairs, edge.from().name(), edge.to().name())
                                .addCall(edge.confidence(), edge.sources());
                    }
                    break;
                case PUBLISHES:
                    publishers.computeIfAbsent(edge.to().name(), k -> new ArrayList<>()).add(edge);
                    break;
                case CONSUMES:
                    consumers.computeIfAbsent(edge.to().name(), k -> new ArrayList<>()).add(edge);
                    break;
                default:
                    // EXPOSES ve CALLS_ENDPOINT endpoint seviyesindedir; servis bağımlılığı CALLS'tan gelir.
                    break;
            }
        }

        consumers.forEach((topic, topicConsumers) -> {
            for (MergedEdge consumer : topicConsumers) {
                for (MergedEdge publisher : publishers.getOrDefault(topic, List.of())) {
                    String from = consumer.from().name();
                    String to = publisher.from().name();
                    if (from.equals(to)) {
                        continue;
                    }
                    accumulator(pairs, from, to).addMessaging(topic,
                            Math.min(consumer.confidence(), publisher.confidence()),
                            consumer.sources(), publisher.sources());
                }
            }
        });

        List<DerivedDependency> result = new ArrayList<>(pairs.size());
        pairs.forEach((pair, acc) -> result.add(new DerivedDependency(pair.from(), pair.to(),
                acc.hasCall ? RelationType.CALLS : RelationType.CONSUMES, acc.confidence,
                acc.confidence >= certainThreshold ? EdgeClass.KESIN : EdgeClass.POTANSIYEL,
                acc.sources, new ArrayList<>(acc.via))));
        return result;
    }

    private static Accumulator accumulator(Map<Pair, Accumulator> pairs, String from, String to) {
        return pairs.computeIfAbsent(new Pair(from, to), k -> new Accumulator());
    }

    private record Pair(String from, String to) implements Comparable<Pair> {

        @Override
        public int compareTo(Pair other) {
            int byFrom = from.compareTo(other.from);
            return byFrom != 0 ? byFrom : to.compareTo(other.to);
        }
    }

    private static final class Accumulator {
        private boolean hasCall;
        private int confidence;
        private final Set<Source> sources = EnumSet.noneOf(Source.class);
        private final Set<String> via = new TreeSet<>();

        void addCall(int pathConfidence, Set<Source> edgeSources) {
            hasCall = true;
            confidence = Math.max(confidence, pathConfidence);
            sources.addAll(edgeSources);
        }

        void addMessaging(String topic, int pathConfidence, Set<Source> consumerSources,
                Set<Source> publisherSources) {
            via.add(topic);
            confidence = Math.max(confidence, pathConfidence);
            sources.addAll(consumerSources);
            sources.addAll(publisherSources);
        }
    }
}
