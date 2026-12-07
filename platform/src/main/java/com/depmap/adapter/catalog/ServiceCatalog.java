package com.depmap.adapter.catalog;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Servis meta verisi ve alias çözümü. services.yaml'da olmayan servis için uyarı verir ve
 * varsayılan tier'ı döner (Analiz Kuralları bölüm 7).
 */
public final class ServiceCatalog {

    private static final Logger log = LoggerFactory.getLogger(ServiceCatalog.class);

    private final Map<String, ServiceInfo> byName = new LinkedHashMap<>();
    private final AliasTable aliases;
    private final int defaultTier;
    // Her ingest turunda aynı servis tekrar sorulur; uyarı servis başına bir kez yeter, log şişmesin.
    private final Set<String> unknownServices = ConcurrentHashMap.newKeySet();

    public ServiceCatalog(List<ServiceInfo> services, AliasTable aliases, int defaultTier) {
        if (defaultTier < 1 || defaultTier > 3) {
            throw new IllegalArgumentException(
                    "varsayılan tier (CATALOG_DEFAULT_TIER) 1-3 arasında olmalı: " + defaultTier);
        }
        services.forEach(s -> byName.put(s.name(), s));
        this.aliases = Objects.requireNonNull(aliases, "aliases");
        this.defaultTier = defaultTier;
    }

    /** Ham adı (alias olabilir) kanonik ada çevirip servisi bulur. */
    public Optional<ServiceInfo> find(String rawName) {
        return Optional.ofNullable(byName.get(aliases.resolve(rawName)));
    }

    /** Servisin tier'ı; katalogda yoksa uyarı verilir (servis başına bir kez) ve varsayılan tier döner. */
    public int tierOf(String rawName) {
        Optional<ServiceInfo> service = find(rawName);
        if (service.isPresent()) {
            return service.get().tier();
        }
        String canonical = aliases.resolve(rawName);
        if (unknownServices.add(canonical)) {
            log.warn("'{}' services.yaml'da yok; tier {} varsayıldı", canonical, defaultTier);
        }
        return defaultTier;
    }

    /** Şimdiye kadar sorulan ve katalogda bulunmayan servisler. */
    public Set<String> unknownServices() {
        return Collections.unmodifiableSet(unknownServices);
    }

    public List<ServiceInfo> services() {
        return List.copyOf(byName.values());
    }

    public AliasTable aliases() {
        return aliases;
    }
}
