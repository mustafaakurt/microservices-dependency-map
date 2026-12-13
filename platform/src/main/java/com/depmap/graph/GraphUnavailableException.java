package com.depmap.graph;

/** Neo4j'ye ulaşılamadığında okuma sınıfının attığı hata; API bunu 503 GRAPH_NOT_READY'ye çevirir. */
public class GraphUnavailableException extends RuntimeException {

    public GraphUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
