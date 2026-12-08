package com.depmap.adapter;

import java.util.Objects;

/**
 * Ham kayıttaki bir uç: kaynağın verdiği ad ve tipi.
 *
 * <p>Ad henüz kanonik değildir; alias çözümü ve kimlik eşleme birleştirme motorunun işidir,
 * bu yüzden burada yalnızca boş olmaması denetlenir.
 */
public record NodeRef(String name, NodeKind kind) {

    public NodeRef {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name boş olamaz");
        }
    }

    public static NodeRef service(String name) {
        return new NodeRef(name, NodeKind.SERVICE);
    }

    public static NodeRef endpoint(String name) {
        return new NodeRef(name, NodeKind.ENDPOINT);
    }

    public static NodeRef topic(String name) {
        return new NodeRef(name, NodeKind.TOPIC);
    }
}
