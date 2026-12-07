package com.depmap.adapter.catalog;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.DuplicateKeyException;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/**
 * Katalog dosyaları için YAML okuyucu. Tekrarlanan anahtarlar yasaktır: SnakeYAML varsayılanda son
 * değeri sessizce tutar, bu da aynı alias'ın iki servise yazılmasını görünmez kılardı.
 * SafeConstructor yalnızca standart tipleri üretir; dosyadan sınıf örneği yaratılmaz.
 */
public final class StrictYaml {

    private StrictYaml() {
    }

    /** Dosyayı okur; okunamaz veya ayrıştırılamazsa {@link CatalogValidationException} fırlatır. */
    public static Object load(Path file) {
        String text;
        try {
            text = Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new CatalogValidationException(file,
                    List.of("dosya okunamadı (" + e.getClass().getSimpleName() + ": " + e.getMessage() + ")"));
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        try {
            return new Yaml(new SafeConstructor(options)).load(text);
        } catch (DuplicateKeyException e) {
            throw new CatalogValidationException(file, List.of("tekrarlanan anahtar: " + e.getProblem()
                    + " (satır " + (e.getProblemMark().getLine() + 1) + ")"));
        } catch (YAMLException e) {
            throw new CatalogValidationException(file, List.of("YAML ayrıştırılamadı: " + e.getMessage()));
        }
    }
}
