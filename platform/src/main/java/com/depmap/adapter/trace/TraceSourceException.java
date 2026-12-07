package com.depmap.adapter.trace;

/**
 * Tempo okunamadı: bağlantı yok, HTTP hatası veya bozuk yanıt. Çağıran taraf (ingest) bunu
 * yakalayıp TRACE kaynağını {@code FAILED} olarak raporlar; diğer kaynaklar çalışmaya devam eder.
 */
public class TraceSourceException extends RuntimeException {

    public TraceSourceException(String message) {
        super(message);
    }

    public TraceSourceException(String message, Throwable cause) {
        super(message, cause);
    }
}
