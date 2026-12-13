package com.depmap.api;

import com.depmap.graph.GraphUnavailableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** API hatalarını sözleşmedeki tek biçime ({@link ApiError}) çevirir. */
@RestControllerAdvice(basePackageClasses = ApiExceptionHandler.class)
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> api(ApiException e) {
        return ResponseEntity.status(e.status()).body(e.toError());
    }

    /** Neo4j'ye ulaşılamaması istemci için "graf hazır değil"dir; ham 500 olarak sızmaz. */
    @ExceptionHandler(GraphUnavailableException.class)
    ResponseEntity<ApiError> graphUnavailable(GraphUnavailableException e) {
        log.warn("Graf okunamadı, 503 dönülüyor: {}", e.getMessage());
        return api(ApiException.graphNotReady("Neo4j'ye ulasilamiyor",
                "Neo4j bağlantısını kontrol edin (NEO4J_URI, NEO4J_PASSWORD); durum /actuator/health/readiness'ta"));
    }

    /** Sayı beklenen parametreye sayı olmayan değer (örn. {@code depth=abc}). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException e) {
        if ("depth".equals(e.getName())) {
            return api(AnalysisService.invalidDepth(String.valueOf(e.getValue())));
        }
        if ("minConfidence".equals(e.getName())) {
            return api(AnalysisService.invalidMinConfidence(String.valueOf(e.getValue())));
        }
        return api(ApiException.invalidParameter("Gecersiz parametre: " + e.getName(),
                "Parametrenin biçimini API sözleşmesinden kontrol edin"));
    }
}
