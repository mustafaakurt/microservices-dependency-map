package com.depmap.adapter.catalog;

import java.nio.file.Path;
import java.util.List;

/** Katalog dosyası geçersiz. Tüm hatalar toplanır ve tek seferde bildirilir. */
public class CatalogValidationException extends RuntimeException {

    private final Path file;
    private final List<String> errors;

    public CatalogValidationException(Path file, List<String> errors) {
        super(file + " geçersiz:\n - " + String.join("\n - ", errors));
        this.file = file;
        this.errors = List.copyOf(errors);
    }

    public Path file() {
        return file;
    }

    public List<String> errors() {
        return errors;
    }
}
