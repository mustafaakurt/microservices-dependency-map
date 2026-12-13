package com.depmap.adapter.staticscan;

import com.depmap.adapter.RawRelation;
import java.util.List;

public final class ExposedEndpointDetector implements Detector {

    @Override
    public List<RawRelation> detect(ServiceContext context) {
        return List.of();
    }
}
