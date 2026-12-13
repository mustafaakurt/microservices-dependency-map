package com.depmap.graph;

import java.util.List;

/** Bir servisin yayınladığı ve tükettiği topic anahtarları ({@code broker:ad}), alfabetik. */
public record TopicLinks(List<String> publishes, List<String> consumes) {

    public TopicLinks {
        publishes = List.copyOf(publishes);
        consumes = List.copyOf(consumes);
    }
}
