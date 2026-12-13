package com.depmap.adapter.staticscan;

import com.depmap.adapter.NodeRef;
import com.depmap.adapter.RawRelation;
import com.depmap.adapter.RelationType;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Bir servisin taranması sırasında dedektörlere verilen bağlam. */
public final class ServiceContext {

    public ServiceContext(String serviceName, Path root, List<SourceFile> sources, Map<String, String> config,
            Instant observedAt) {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public String serviceName() {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public Path root() {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public List<SourceFile> sources() {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public Instant observedAt() {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public Optional<String> resolve(String value) {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public RawRelation relation(RelationType type, NodeRef to) {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public void warn(String message) {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }

    public List<String> warnings() {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }
}
