package com.depmap.testsupport;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.yaml.snakeyaml.Yaml;

import com.depmap.adapter.RelationType;
import com.depmap.merge.EdgeClass;

/**
 * {@code config/ground-truth.yaml} ilişki listesi. Testler beklenen değeri koddan değil bu dosyadan
 * alır (AGENTS.md). Maven testleri platform modül dizininden çalıştırır.
 */
public final class GroundTruth {

    public static final Path FILE = Path.of("..", "config", "ground-truth.yaml");

    /**
     * Bir ground truth ilişkisi; mesajlaşmada {@code from} servis, {@code to} topic adıdır.
     * Topic, TraceAdapter'ın ham adlandırmasıyla ({@code kafka:<topic>}) verilir.
     */
    public record Relation(int id, RelationType type, String from, String to, List<String> expectedSources) {
    }

    /** Etki senaryosundaki bir servis; {@code distance} DEPENDS_ON zincirindeki en kısa uzaklıktır. */
    public record Impacted(String service, int distance) {
    }

    /** Etki senaryosundaki bir servis ve senaryodaki listesine göre sınıfı (certain → KESIN). */
    public record ClassifiedImpact(String service, int distance, EdgeClass impactClass) {
    }

    private GroundTruth() {
    }

    /** {@code changed} servisi değişince etkilenenler, ground truth'taki sınıflarıyla. */
    @SuppressWarnings("unchecked")
    public static List<ClassifiedImpact> classifiedImpactOf(String changed) {
        Map<String, Object> scenario = scenario(changed);
        List<ClassifiedImpact> result = new ArrayList<>();
        for (String key : List.of("certain", "potential")) {
            EdgeClass impactClass = "certain".equals(key) ? EdgeClass.KESIN : EdgeClass.POTANSIYEL;
            for (Map<String, Object> m : (List<Map<String, Object>>) scenario.get(key)) {
                result.add(new ClassifiedImpact((String) m.get("service"), (Integer) m.get("distance"), impactClass));
            }
        }
        return result;
    }

    /** Etki senaryosu tanımlı servisler, dosyadaki sırayla. */
    @SuppressWarnings("unchecked")
    public static List<String> impactScenarios() {
        List<Map<String, Object>> scenarios = (List<Map<String, Object>>) load().get("impact");
        return scenarios.stream().map(s -> (String) s.get("changed")).toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> scenario(String changed) {
        List<Map<String, Object>> scenarios = (List<Map<String, Object>>) load().get("impact");
        return scenarios.stream().filter(s -> changed.equals(s.get("changed"))).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("etki senaryosu yok: " + changed));
    }

    /** {@code changed} servisi değişince etkilenenler: kesin ve potansiyel birlikte. */
    @SuppressWarnings("unchecked")
    public static List<Impacted> impactOf(String changed) {
        Map<String, Object> scenario = scenario(changed);
        List<Impacted> result = new ArrayList<>();
        for (String key : List.of("certain", "potential")) {
            for (Map<String, Object> m : (List<Map<String, Object>>) scenario.get(key)) {
                result.add(new Impacted((String) m.get("service"), (Integer) m.get("distance")));
            }
        }
        return result;
    }

    /** Beklenen bağımlılık döngüleri (boyutu 1'den büyük SCC'ler); üye sırası anlamsızdır. */
    @SuppressWarnings("unchecked")
    public static List<Set<String>> cycles() {
        List<List<String>> list = (List<List<String>>) load().get("cycles");
        return list.stream().map(c -> (Set<String>) new HashSet<>(c)).toList();
    }

    @SuppressWarnings("unchecked")
    public static List<Relation> relations() {
        List<Map<String, Object>> list = (List<Map<String, Object>>) load().get("relations");
        return list.stream().map(GroundTruth::toRelation).toList();
    }

    private static Map<String, Object> load() {
        try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            return new Yaml().load(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Relation toRelation(Map<String, Object> m) {
        RelationType type = RelationType.valueOf((String) m.get("type"));
        boolean messaging = m.containsKey("topic");
        String from = (String) (messaging ? m.get("service") : m.get("from"));
        String to = messaging ? "kafka:" + m.get("topic") : (String) m.get("to");
        return new Relation((Integer) m.get("id"), type, from, to, (List<String>) m.get("expectedSources"));
    }
}
