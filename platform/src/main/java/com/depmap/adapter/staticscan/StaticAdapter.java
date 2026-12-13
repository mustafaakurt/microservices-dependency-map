package com.depmap.adapter.staticscan;

import com.depmap.adapter.RawRelation;
import com.depmap.adapter.Source;
import com.depmap.adapter.SourceAdapter;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;

/** STATIC kaynağı: ayardaki kökleri dolaşır. */
public final class StaticAdapter implements SourceAdapter {

    public static final String NOT_CONFIGURED = "STATIC kaynağı yapılandırılmadı";

    public StaticAdapter(List<Path> roots, ServiceScanner scanner, Clock clock) {
    }

    @Override
    public Source source() {
        return Source.STATIC;
    }

    @Override
    public List<RawRelation> collect() {
        throw new UnsupportedOperationException("C6: henüz yazılmadı");
    }
}
