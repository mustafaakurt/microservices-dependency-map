package com.depmap.adapter.staticscan;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import com.depmap.adapter.Source;
import com.github.javaparser.ast.Node;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Bir servisin taranması sırasında dedektörlere verilen bağlam: servis adı, Java kaynaklarının sözdizimi
 * ağaçları, servisin kendi ayarları ve uyarı listesi. Dedektörler birbirini bilmez; ortak olan yalnızca budur.
 */
public final class ServiceContext {

    private final String serviceName;
    private final Path root;
    private final List<SourceFile> sources;
    private final SpringConfig config;
    private final Instant observedAt;
    private final List<String> warnings = new ArrayList<>();

    ServiceContext(String serviceName, Path root, List<SourceFile> sources, SpringConfig config, Instant observedAt) {
        this.serviceName = Objects.requireNonNull(serviceName, "serviceName");
        this.root = Objects.requireNonNull(root, "root");
        this.sources = List.copyOf(sources);
        this.config = Objects.requireNonNull(config, "config");
        this.observedAt = Objects.requireNonNull(observedAt, "observedAt");
    }

    /** {@code spring.application.name}; kayıtların kaynak ucu. */
    public String serviceName() {
        return serviceName;
    }

    public Path root() {
        return root;
    }

    /** {@code src/main/java} altındaki, ayrıştırılabilen Java dosyaları. */
    public List<SourceFile> sources() {
        return sources;
    }

    /** Tarama zamanı; tüm kayıtların {@code observedAt} değeri. */
    public Instant observedAt() {
        return observedAt;
    }

    /** {@code ${anahtar:varsayılan}} yer tutucularını servisin ayarlarıyla çözer; çözülemezse boş. */
    public Optional<String> resolve(String value) {
        return config.resolve(value);
    }

    /** Bu servisten çıkan STATIC kayıt. */
    public RawRelation relation(RelationType type, NodeRef to) {
        return new RawRelation(type, NodeRef.service(serviceName), to, Source.STATIC, observedAt);
    }

    public void warn(String message) {
        warnings.add(serviceName + ": " + message);
    }

    /** Dosya ve satırla birlikte uyarı: "servis: src/main/java/x/A.java:12: mesaj". */
    public void warn(SourceFile file, Node node, String message) {
        String line = node.getBegin().map(p -> ":" + p.line).orElse("");
        warn(file.path().toString().replace('\\', '/') + line + ": " + message);
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }
}
