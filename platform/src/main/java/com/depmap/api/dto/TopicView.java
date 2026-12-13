package com.depmap.api.dto;

import java.util.List;

/** Servisin yayınladığı ve tükettiği topic'ler. */
public record TopicView(List<String> publishes, List<String> consumes) {
}
