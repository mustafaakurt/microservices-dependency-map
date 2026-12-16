package com.depmap.graph;

import java.util.List;
import java.util.Objects;

/**
 * Bir servisin sunduğu endpoint ve onu çağıran servisler.
 *
 * @param callers {@code CALLS_ENDPOINT} ile çağıran servisler ve kenar güvenleri, ada göre sıralı; veri yoksa boş
 */
public record EndpointNode(String method, String path, List<EndpointCaller> callers) {

    public EndpointNode {
        Objects.requireNonNull(callers, "callers");
        callers = List.copyOf(callers);
    }

    public List<String> callerNames() {
        return callers.stream().map(EndpointCaller::service).toList();
    }
}
