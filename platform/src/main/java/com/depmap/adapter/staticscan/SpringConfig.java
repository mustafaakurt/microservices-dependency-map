package com.depmap.adapter.staticscan;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * Servisin kendi reposundaki temel Spring ayar dosyaları ({@code application.yml}, {@code .yaml},
 * {@code .properties}) düz anahtar-değer olarak. Profil dosyaları ({@code application-<profil>.yml}) ve
 * profil belgeleri ({@code spring.config.activate.on-profile}) okunmaz: hangi profilin çalıştığı repodan
 * bilinemez. Ortam değişkenleri de okunmaz; tarama çalışma ortamından bağımsız kalır.
 */
final class SpringConfig {

    static final String APPLICATION_NAME = "spring.application.name";
    private static final List<String> FILES = List.of("application.yml", "application.yaml", "application.properties");
    private static final String PROFILE_KEY = "spring.config.activate.on-profile";
    private static final int MAX_DEPTH = 10;

    private final Map<String, String> values;

    SpringConfig(Map<String, String> values) {
        this.values = Map.copyOf(values);
    }

    /**
     * {@code serviceRoot/src/main/resources} altındaki dosyalar, Spring sırasıyla: sonra okunan önceki değeri
     * ezer (.properties en son). Okunamayan dosya {@code warnings}'e yazılır.
     */
    static SpringConfig load(Path serviceRoot, List<String> warnings) {
        Map<String, String> values = new LinkedHashMap<>();
        Path resources = serviceRoot.resolve("src/main/resources");
        for (String name : FILES) {
            Path file = resources.resolve(name);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            try {
                if (name.endsWith(".properties")) {
                    readProperties(file, values);
                } else {
                    readYaml(file, values);
                }
            } catch (IOException | RuntimeException e) {
                warnings.add(serviceRoot.relativize(file) + " okunamadı: " + e.getMessage());
            }
        }
        return new SpringConfig(values);
    }

    Map<String, String> values() {
        return values;
    }

    Optional<String> applicationName() {
        return Optional.ofNullable(values.get(APPLICATION_NAME)).flatMap(this::resolve)
                .map(String::trim).filter(s -> !s.isEmpty());
    }

    /**
     * {@code ${anahtar:varsayılan}} yer tutucularını (iç içe olanlar dahil) çözer. Anahtar ayarda yoksa
     * varsayılana düşer; varsayılan da yoksa veya ifade SpEL ({@code #{...}}) ise boş döner.
     */
    Optional<String> resolve(String value) {
        return resolve(value, values, 0);
    }

    static Optional<String> resolve(String value, Map<String, String> values, int depth) {
        if (value == null || depth > MAX_DEPTH || value.contains("#{")) {
            return Optional.empty();
        }
        StringBuilder out = new StringBuilder();
        int i = 0;
        while (i < value.length()) {
            int start = value.indexOf("${", i);
            if (start < 0) {
                out.append(value, i, value.length());
                break;
            }
            int end = matchingBrace(value, start + 2);
            if (end < 0) {
                return Optional.empty();
            }
            out.append(value, i, start);
            Optional<String> inner = resolvePlaceholder(value.substring(start + 2, end), values, depth);
            if (inner.isEmpty()) {
                return Optional.empty();
            }
            out.append(inner.get());
            i = end + 1;
        }
        return Optional.of(out.toString());
    }

    private static Optional<String> resolvePlaceholder(String body, Map<String, String> values, int depth) {
        int colon = topLevelColon(body);
        String key = colon < 0 ? body : body.substring(0, colon);
        String raw = values.get(key.trim());
        if (raw != null) {
            return resolve(raw, values, depth + 1);
        }
        return colon < 0 ? Optional.empty() : resolve(body.substring(colon + 1), values, depth + 1);
    }

    private static int matchingBrace(String s, int from) {
        int depth = 1;
        for (int i = from; i < s.length(); i++) {
            if (s.startsWith("${", i)) {
                depth++;
                i++;
            } else if (s.charAt(i) == '}' && --depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static int topLevelColon(String s) {
        int depth = 0;
        for (int i = 0; i < s.length(); i++) {
            if (s.startsWith("${", i)) {
                depth++;
                i++;
            } else if (s.charAt(i) == '}') {
                depth--;
            } else if (s.charAt(i) == ':' && depth == 0) {
                return i;
            }
        }
        return -1;
    }

    private static void readProperties(Path file, Map<String, String> values) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        properties.stringPropertyNames().forEach(k -> values.put(k, properties.getProperty(k)));
    }

    private static void readYaml(Path file, Map<String, String> values) throws IOException {
        Yaml yaml = new Yaml(new SafeConstructor(new LoaderOptions()));
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            for (Object document : yaml.loadAll(reader)) {
                Map<String, String> flat = new LinkedHashMap<>();
                flatten("", document, flat);
                if (!flat.containsKey(PROFILE_KEY)) {
                    flat.forEach(values::put);
                }
            }
        }
    }

    private static void flatten(String prefix, Object node, Map<String, String> out) {
        if (node instanceof Map<?, ?> map) {
            map.forEach((k, v) -> flatten(prefix.isEmpty() ? String.valueOf(k) : prefix + "." + k, v, out));
        } else if (node instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                flatten(prefix + "[" + i + "]", list.get(i), out);
            }
            // Spring, virgülle ayrılmış liste değerini de kabul eder (topics: a,b).
            out.putIfAbsent(prefix, String.join(",", list.stream().map(String::valueOf).toList()));
        } else if (node != null && !prefix.isEmpty()) {
            out.putIfAbsent(prefix, String.valueOf(node));
        }
    }
}
