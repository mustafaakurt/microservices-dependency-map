package com.depmap.adapter.staticscan;

/** Tarama kökü okunamadı (yol yok, okunamıyor); tur bu kaynağı FAILED işaretler. */
public class StaticScanException extends RuntimeException {

    public StaticScanException(String message) {
        super(message);
    }

    public StaticScanException(String message, Throwable cause) {
        super(message, cause);
    }
}
