package com.depmap.graph;

import java.util.List;
import java.util.Objects;

/**
 * Bir servisin sunduğu endpoint ve onu çağıran servisler.
 *
 * @param callers {@code CALLS_ENDPOINT} ile çağıran servisler, alfabetik; veri yoksa boş
 */
public record EndpointNode(String method, String path, List<String> callers) {

    public EndpointNode {
        Objects.requireNonNull(callers, "callers");
        callers = List.copyOf(callers);
    }
}
