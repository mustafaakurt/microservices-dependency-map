package com.depmap.api.dto;

import java.util.List;

/** Servisin sunduğu endpoint ve onu çağıran servisler. */
public record EndpointView(String method, String path, List<String> callers) {
}
