package com.depmap.adapter.catalog;

import java.util.List;
import java.util.Map;

/** YAML'dan okunan ham değerler için küçük yardımcılar. */
public final class YamlValues {

    private YamlValues() {
    }

    /** Değer boş olmayan bir metinse kırpılmış hali, değilse null. */
    public static String nonBlankString(Object value) {
        return value instanceof String text && !text.isBlank() ? text.trim() : null;
    }

    /** İsteğe bağlı metin alanı: yoksa null, metin değilse hata eklenir. */
    static String optionalString(Map<?, ?> fields, String key, String where, List<String> errors) {
        Object value = fields.get(key);
        if (value == null || value instanceof String) {
            return (String) value;
        }
        errors.add(where + ": " + key + " metin olmalı, bulunan: " + value);
        return null;
    }
}
