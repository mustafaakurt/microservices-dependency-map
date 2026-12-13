package com.depmap.graph;

import java.util.Objects;

/**
 * Neo4j'deki Service düğümü. Katalogda olmayan (yalnızca trace'te görülen) servisin team, domain,
 * contact ve tier değerleri null'dır; external yoksa false sayılır.
 */
public record ServiceNode(String name, String team, String domain, String contact, Integer tier, boolean external) {

    public ServiceNode {
        Objects.requireNonNull(name, "name");
    }
}
