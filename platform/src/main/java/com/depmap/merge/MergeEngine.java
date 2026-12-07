package com.depmap.merge;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.depmap.adapter.NodeKind;
import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationMetrics;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;

/**
 * Birleştirme motoru (Mimari bölüm 4): kimlik eşleme, tekilleştirme, kaynak birleştirme ve güven
 * skoru. Saf fonksiyondur; alias tablosu ve "şimdi" dışarıdan verilir.
 */
public final class MergeEngine {

    private static final Logger log = LoggerFactory.getLogger(MergeEngine.class);

    private static final Comparator<NodeRef> NODE_ORDER =
            Comparator.comparing(NodeRef::kind).thenComparing(NodeRef::name);
    private static final Comparator<Key> KEY_ORDER = Comparator.comparing(Key::type)
            .thenComparing(Key::from, NODE_ORDER)
            .thenComparing(Key::to, NODE_ORDER);
    // Ondalık toplamlar sıraya duyarlıdır; girdi sırası sonucu değiştirmesin diye kayıtlar sabit sıraya dizilir.
    private static final Comparator<RawRelation> RECORD_ORDER = Comparator.comparing(RawRelation::observedAt)
            .thenComparing(r -> r.metrics().callCount(), Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(r -> r.metrics().errorRate(), Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparing(r -> r.metrics().p95Millis(), Comparator.nullsFirst(Comparator.naturalOrder()));

    private final ConfidenceScorer scorer;

    public MergeEngine(ConfidenceScorer scorer) {
        this.scorer = Objects.requireNonNull(scorer, "scorer");
    }

    /**
     * @param records adapter'ların ürettiği ham kayıtlar
     * @param aliases alias -> kanonik servis adı
     * @param now bayatlığın ölçüldüğü an
     */
    public MergeResult merge(Collection<RawRelation> records, Map<String, String> aliases, Instant now) {
        Objects.requireNonNull(records, "records");
        Objects.requireNonNull(aliases, "aliases");
        Objects.requireNonNull(now, "now");

        Map<Key, List<RawRelation>> groups = new TreeMap<>(KEY_ORDER);
        Set<String> warnings = new TreeSet<>();
        for (RawRelation record : records) {
            NodeRef from = canonical(record.from(), aliases);
            NodeRef to = canonical(record.to(), aliases);
            if (isSelfLoop(from, to)) {
                warnings.add(String.format("%s kaydı '%s' -> '%s' (%s) alias çözümünden sonra aynı servise ('%s')"
                        + " iniyor; kayıt atıldı", record.type(), record.from().name(), record.to().name(),
                        record.source(), from.name()));
                continue;
            }
            groups.computeIfAbsent(new Key(record.type(), from, to), k -> new ArrayList<>()).add(record);
        }
        warnings.forEach(log::warn);

        List<MergedEdge> edges = new ArrayList<>(groups.size());
        groups.forEach((key, group) -> edges.add(toEdge(key, group, now)));
        return new MergeResult(edges, new ArrayList<>(warnings));
    }

    private static NodeRef canonical(NodeRef ref, Map<String, String> aliases) {
        switch (ref.kind()) {
            case SERVICE:
                return NodeRef.service(aliases.getOrDefault(ref.name(), ref.name()));
            case ENDPOINT:
                return NodeRef.endpoint(EndpointNormalizer.normalize(ref.name(), aliases));
            default:
                return ref;
        }
    }

    // Bir servisin kendine bağımlılığı etki analizinde anlamsızdır ve alias hatasının işaretidir.
    private static boolean isSelfLoop(NodeRef from, NodeRef to) {
        return from.kind() == NodeKind.SERVICE && to.kind() == NodeKind.SERVICE && from.name().equals(to.name());
    }

    private MergedEdge toEdge(Key key, List<RawRelation> group, Instant now) {
        group.sort(RECORD_ORDER);
        Set<Source> sources = EnumSet.noneOf(Source.class);
        Instant firstSeen = null;
        Instant lastSeen = null;
        List<RawRelation> traces = new ArrayList<>();
        for (RawRelation record : group) {
            sources.add(record.source());
            firstSeen = firstSeen == null || record.observedAt().isBefore(firstSeen) ? record.observedAt() : firstSeen;
            lastSeen = lastSeen == null || record.observedAt().isAfter(lastSeen) ? record.observedAt() : lastSeen;
            if (record.source() == Source.TRACE) {
                traces.add(record);
            }
        }

        Instant traceLastSeen = traces.isEmpty() ? null : traces.get(traces.size() - 1).observedAt();
        RelationMetrics metrics = traces.isEmpty() ? RelationMetrics.NONE : combine(traces);
        Confidence confidence = scorer.score(sources, metrics.callCount(), traceLastSeen, now);
        return new MergedEdge(key.type(), key.from(), key.to(), sources, confidence.value(),
                confidence.edgeClass(), metrics, firstSeen, lastSeen, traceLastSeen);
    }

    /** callCount toplanır, errorRate çağrı sayısıyla ağırlıklanır, p95 için en kötüsü alınır (yüzdelik toplanamaz). */
    private static RelationMetrics combine(List<RawRelation> traces) {
        Long callCount = null;
        double weightedErrors = 0.0;
        long weight = 0;
        Double p95 = null;
        for (RawRelation trace : traces) {
            RelationMetrics m = trace.metrics();
            if (m.callCount() != null) {
                callCount = (callCount == null ? 0L : callCount) + m.callCount();
                if (m.errorRate() != null) {
                    weightedErrors += m.errorRate() * m.callCount();
                    weight += m.callCount();
                }
            }
            if (m.p95Millis() != null) {
                p95 = p95 == null ? m.p95Millis() : Math.max(p95, m.p95Millis());
            }
        }
        Double errorRate = weight > 0 ? weightedErrors / weight : null;
        return new RelationMetrics(callCount, errorRate, p95);
    }

    private record Key(RelationType type, NodeRef from, NodeRef to) {
    }
}
