package com.depmap.adapter.staticscan;

import com.github.javaparser.ast.CompilationUnit;
import java.nio.file.Path;
import java.util.Objects;

/** Servis kökünün altındaki bir Java dosyası ve sözdizimi ağacı; {@code path} servis köküne görelidir. */
public record SourceFile(Path path, CompilationUnit unit) {

    public SourceFile {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(unit, "unit");
    }
}
