package com.depmap.adapter.manual;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.depmap.adapter.NodeKind;
import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;
import com.depmap.adapter.catalog.AliasTable;
import com.depmap.adapter.catalog.CatalogValidationException;
import com.depmap.adapter.catalog.ServiceInfo;
import com.depmap.adapter.catalog.StrictYaml;
import com.depmap.adapter.catalog.YamlValues;

/**
 * dependencies.yaml okur: {@code MANUAL} kaynaklı ham kayıtlar ve alias tablosu (Mimari bölüm 2, 5).
 *
 * <p>Dosya kurucu çağrısında okunur ve doğrulanır; alias çatışması uygulamayı açılışta durdurur.
 * Kayıtlardaki adlar ham kalır, alias çözümü birleştirme motorunun işidir.
 */
public final class ManualAdapter implements SourceAdapter {

    private static final Logger log = LoggerFactory.getLogger(ManualAdapter.class);

    private final AliasTable aliases;
    private final List<RawRelation> relations;
    private final List<String> warnings;

    public ManualAdapter(Path dependenciesFile, Collection<ServiceInfo> knownServices, Clock clock) {
        Object root = StrictYaml.load(dependenciesFile);
        Instant observedAt = clock.instant();
        Set<String> known = knownServices.stream().map(ServiceInfo::name).collect(Collectors.toSet());
        List<String> errors = new ArrayList<>();
        List<String> warns = new ArrayList<>();

        Map<?, ?> sections = Map.of();
        if (root instanceof Map<?, ?> map) {
            sections = map;
        } else if (root != null) {
            errors.add("kök bir eşleme olmalı (aliases, dependencies)");
        }

        this.aliases = new AliasTable(readAliases(sections.get("aliases"), known, errors, warns));
        this.relations = readDependencies(sections.get("dependencies"), known, observedAt, errors, warns);

        if (!errors.isEmpty()) {
            throw new CatalogValidationException(dependenciesFile, errors);
        }
        warns.forEach(w -> log.warn("{}: {}", dependenciesFile, w));
        this.warnings = List.copyOf(warns);
    }

    @Override
    public Source source() {
        return Source.MANUAL;
    }

    @Override
    public List<RawRelation> collect() {
        return relations;
    }

    public AliasTable aliases() {
        return aliases;
    }

    /** Okuma sırasında üretilen uyarılar (bilinmeyen servis, katalogda olmayan alias hedefi). */
    public List<String> warnings() {
        return warnings;
    }

    private static Map<String, String> readAliases(
            Object section, Set<String> known, List<String> errors, List<String> warns) {
        Map<String, String> raw = new LinkedHashMap<>();
        if (section == null) {
            return raw;
        }
        if (!(section instanceof Map<?, ?> map)) {
            errors.add("aliases bir eşleme olmalı (alias: kanonik-ad)");
            return raw;
        }
        map.forEach((key, value) -> {
            String alias = YamlValues.nonBlankString(key);
            String target = YamlValues.nonBlankString(value);
            if (alias == null || target == null) {
                errors.add("aliases." + key + ": alias ve hedef boş olmayan metin olmalı");
            } else {
                raw.put(alias, target);
            }
        });

        raw.forEach((alias, target) -> {
            String where = "aliases." + alias;
            if (alias.equals(target)) {
                return;
            }
            if (known.contains(alias)) {
                errors.add(where + ": '" + alias + "' bir servisin kanonik adı; '" + target
                        + "' servisine eşlenemez");
            } else if (raw.containsKey(target) && !raw.get(target).equals(target)) {
                errors.add(where + ": hedef '" + target + "' de bir alias; alias zinciri desteklenmez");
            } else if (!known.contains(target)) {
                warns.add(where + ": hedef '" + target + "' services.yaml'da yok");
            }
        });
        return raw;
    }

    private List<RawRelation> readDependencies(Object section, Set<String> known, Instant observedAt,
            List<String> errors, List<String> warns) {
        List<RawRelation> result = new ArrayList<>();
        if (section == null) {
            return result;
        }
        if (!(section instanceof List<?> entries)) {
            errors.add("dependencies bir liste olmalı");
            return result;
        }
        for (int i = 0; i < entries.size(); i++) {
            String where = "dependencies[" + i + "]";
            if (!(entries.get(i) instanceof Map<?, ?> fields)) {
                errors.add(where + ": bağımlılık bir eşleme olmalı");
                continue;
            }
            String from = YamlValues.nonBlankString(fields.get("from"));
            String to = YamlValues.nonBlankString(fields.get("to"));
            RelationType type = readType(fields.get("type"), where, errors);
            if (from == null) {
                errors.add(where + ": from zorunlu");
            }
            if (to == null) {
                errors.add(where + ": to zorunlu");
            }
            if (from == null || to == null || type == null) {
                continue;
            }

            NodeRef fromRef = NodeRef.service(from);
            NodeRef toRef = new NodeRef(to, targetKind(type));
            for (NodeRef end : List.of(fromRef, toRef)) {
                if (end.kind() == NodeKind.SERVICE && !known.contains(aliases.resolve(end.name()))) {
                    warns.add(where + ": '" + aliases.resolve(end.name()) + "' services.yaml'da yok");
                }
            }
            result.add(new RawRelation(type, fromRef, toRef, Source.MANUAL, observedAt));
        }
        return List.copyOf(result);
    }

    private static RelationType readType(Object value, String where, List<String> errors) {
        if (value == null) {
            errors.add(where + ": type zorunlu");
            return null;
        }
        try {
            return RelationType.valueOf(String.valueOf(value).trim());
        } catch (IllegalArgumentException e) {
            errors.add(where + ": geçersiz type '" + value + "' (geçerli: "
                    + Arrays.toString(RelationType.values()) + ")");
            return null;
        }
    }

    /** Kaynak uç her zaman servistir; hedefin tipi ilişki türünden çıkar (Mimari bölüm 3). */
    private static NodeKind targetKind(RelationType type) {
        return switch (type) {
            case CALLS -> NodeKind.SERVICE;
            case CALLS_ENDPOINT, EXPOSES -> NodeKind.ENDPOINT;
            case PUBLISHES, CONSUMES -> NodeKind.TOPIC;
        };
    }
}
