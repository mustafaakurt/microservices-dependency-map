package com.depmap.graph;

import java.util.Objects;

/**
 * Bir endpoint'i {@code CALLS_ENDPOINT} ile çağıran servis.
 *
 * @param confidence kenarın birleşik güven skoru (1-10); endpoint seviyesi etkide ilk halkanın gücüdür
 */
public record EndpointCaller(String service, int confidence) {

    public EndpointCaller {
        Objects.requireNonNull(service, "service");
    }
}
