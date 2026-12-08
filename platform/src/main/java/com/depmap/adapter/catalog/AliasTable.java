package com.depmap.adapter.catalog;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * alias -> kanonik servis adı (Mimari bölüm 4, kimlik eşleme). Kurallar (çatışma, zincir yok)
 * dosyayı okuyan {@code ManualAdapter} tarafından denetlenir; bu sınıf yalnızca sonucu taşır.
 */
public final class AliasTable {

    private final Map<String, String> aliases;

    public AliasTable(Map<String, String> aliases) {
        Objects.requireNonNull(aliases, "aliases");
        this.aliases = Collections.unmodifiableMap(new LinkedHashMap<>(aliases));
    }

    /** Ad bir alias ise hedefi. */
    public Optional<String> target(String alias) {
        return Optional.ofNullable(aliases.get(alias));
    }

    /** Ad bir alias ise kanonik adı, değilse adın kendisi. */
    public String resolve(String name) {
        return aliases.getOrDefault(name, name);
    }

    public Map<String, String> asMap() {
        return aliases;
    }
}
