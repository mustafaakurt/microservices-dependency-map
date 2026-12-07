package com.depmap.testsupport;

import java.net.URISyntaxException;
import java.net.URL;
import java.nio.file.Path;

import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Test kaynaklarındaki katalog fixture'larına mutlak yol verir; böylece testler çalışma dizinine
 * bağlı kalmaz.
 */
public final class CatalogFixtures {

    private CatalogFixtures() {
    }

    /** {@code src/test/resources/catalog/} altındaki dosyanın mutlak yolu, örn. {@code "valid/services.yaml"}. */
    public static Path path(String relative) {
        URL url = CatalogFixtures.class.getResource("/catalog/" + relative);
        if (url == null) {
            throw new IllegalArgumentException("fixture bulunamadı: catalog/" + relative);
        }
        try {
            return Path.of(url.toURI());
        } catch (URISyntaxException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Spring testleri için geçerli küçük katalog dosyalarını ortam değişkeni olarak kaydeder. */
    public static void registerValid(DynamicPropertyRegistry registry) {
        registry.add("SERVICES_YAML_PATH", () -> path("valid/services.yaml").toString());
        registry.add("DEPENDENCIES_YAML_PATH", () -> path("valid/dependencies.yaml").toString());
    }
}
