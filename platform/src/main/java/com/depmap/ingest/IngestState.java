package com.depmap.ingest;

/** Toplama durumunun {@code state} alanı (REST API Sözleşmesi, ingest bölümü). */
public enum IngestState {
    IDLE,
    RUNNING,
    FAILED
}
