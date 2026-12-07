package com.depmap.testsupport;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.yaml.snakeyaml.Yaml;

import com.depmap.adapter.RelationType;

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

    private GroundTruth() {
    }

    @SuppressWarnings("unchecked")
    public static List<Relation> relations() {
        try (Reader reader = Files.newBufferedReader(FILE, StandardCharsets.UTF_8)) {
            Map<String, Object> root = new Yaml().load(reader);
            List<Map<String, Object>> list = (List<Map<String, Object>>) root.get("relations");
            return list.stream().map(GroundTruth::toRelation).toList();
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
