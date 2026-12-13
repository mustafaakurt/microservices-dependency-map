package com.depmap.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Set;
import java.util.TreeSet;

/**
 * Sözleşme testi: yanıtın alan adları ve JSON tipleri {@code docs/api-examples/} altındaki örnek yanıtla
 * aynı mı? Değerler karşılaştırılmaz. Örnekte ya da yanıtta null olan alanın tipi sınanmaz (null
 * "ölçülmedi" demektir); dizilerde her eleman örneğin ilk elemanıyla karşılaştırılır.
 */
public final class JsonShape {

    public static final Path EXAMPLES = Path.of("..", "docs", "api-examples");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonShape() {
    }

    public static JsonNode example(String file) {
        try {
            return MAPPER.readTree(Files.readString(EXAMPLES.resolve(file)));
        } catch (IOException e) {
            throw new IllegalStateException("örnek yanıt okunamadı: " + file, e);
        }
    }

    public static void assertSameShape(String actualJson, String exampleFile) {
        try {
            assertSameShape("$", example(exampleFile), MAPPER.readTree(actualJson));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void assertSameShape(String path, JsonNode expected, JsonNode actual) {
        if (expected.isNull() || actual.isNull()) {
            return;
        }
        assertThat(actual.getNodeType()).as("%s tipi", path).isEqualTo(expected.getNodeType());
        if (expected.isObject()) {
            assertThat(fieldNames(actual)).as("%s alanları", path).isEqualTo(fieldNames(expected));
            expected.fieldNames().forEachRemaining(f -> assertSameShape(path + "." + f, expected.get(f), actual.get(f)));
        } else if (expected.isArray() && !expected.isEmpty()) {
            for (int i = 0; i < actual.size(); i++) {
                assertSameShape(path + "[" + i + "]", expected.get(0), actual.get(i));
            }
        }
    }

    private static Set<String> fieldNames(JsonNode node) {
        Set<String> names = new TreeSet<>();
        for (Iterator<String> it = node.fieldNames(); it.hasNext();) {
            names.add(it.next());
        }
        return names;
    }
}
