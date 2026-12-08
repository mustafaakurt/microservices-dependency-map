package com.depmap.adapter.catalog;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * services.yaml okur ve doğrular (Analiz Kuralları bölüm 7). Dosya kurucu çağrısında okunur; böylece
 * geçersiz katalog uygulamayı açılışta durdurur. Hatalar toplanır ve tek istisnayla bildirilir.
 */
public final class CatalogAdapter {

    private final List<ServiceInfo> services;

    public CatalogAdapter(Path servicesFile) {
        Object root = StrictYaml.load(servicesFile);
        Object list = root instanceof Map<?, ?> map ? map.get("services") : null;
        if (!(list instanceof List<?> entries)) {
            throw new CatalogValidationException(servicesFile,
                    List.of("services listesi zorunlu (kökte 'services:' altında liste)"));
        }

        List<String> errors = new ArrayList<>();
        List<ServiceInfo> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            String where = "services[" + i + "]";
            if (!(entries.get(i) instanceof Map<?, ?> fields)) {
                errors.add(where + ": servis bir eşleme olmalı");
                continue;
            }
            int errorsBefore = errors.size();

            String name = YamlValues.nonBlankString(fields.get("name"));
            if (name == null) {
                errors.add(where + ": name zorunlu");
            } else {
                where += " (name=" + name + ")";
                if (!seen.add(name)) {
                    errors.add(where + ": '" + name + "' birden fazla kez tanımlı");
                }
            }
            int tier = readTier(fields.get("tier"), where, errors);
            boolean external = readExternal(fields.get("external"), where, errors);
            String team = YamlValues.optionalString(fields, "team", where, errors);
            String domain = YamlValues.optionalString(fields, "domain", where, errors);
            String contact = YamlValues.optionalString(fields, "contact", where, errors);

            if (errors.size() == errorsBefore) {
                result.add(new ServiceInfo(name, team, domain, contact, tier, external));
            }
        }
        if (!errors.isEmpty()) {
            throw new CatalogValidationException(servicesFile, errors);
        }
        this.services = List.copyOf(result);
    }

    public List<ServiceInfo> services() {
        return services;
    }

    private static int readTier(Object value, String where, List<String> errors) {
        if (value == null) {
            errors.add(where + ": tier zorunlu");
            return 0;
        }
        if (value instanceof Integer tier && tier >= 1 && tier <= 3) {
            return tier;
        }
        errors.add(where + ": tier 1-3 arasında olmalı, bulunan: " + value);
        return 0;
    }

    private static boolean readExternal(Object value, String where, List<String> errors) {
        if (value == null) {
            return false;
        }
        if (value instanceof Boolean external) {
            return external;
        }
        errors.add(where + ": external true veya false olmalı, bulunan: " + value);
        return false;
    }
}
