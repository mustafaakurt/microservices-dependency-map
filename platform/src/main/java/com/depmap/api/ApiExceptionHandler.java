package com.depmap.api;

import com.depmap.graph.GraphUnavailableException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * /api/v1 altındaki tüm hataları sözleşmedeki tek biçime ({@link ApiError}) çevirir (sözleşme bölüm 1).
 *
 * <p>Bilinmeyen yol ve desteklenmeyen metot hatası bir controller'a ulaşmadan oluşur; bu yüzden advice paket
 * sınırı olmadan kaydedilir ve yolu kendisi denetler. /api/v1 dışındaki istekte (actuator, springdoc, statik
 * dosya) aynı istisnayı yeniden fırlatır; Spring yanıtı kendi biçiminde üretmeye devam eder.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    static final String API_BASE_PATH = "/api/v1";
    static final String INTERNAL_ERROR_MESSAGE = "Beklenmeyen bir hata oluştu";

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

    /** Sayı beklenen parametreye sayı olmayan değer (örn. {@code minConfidence=abc}). */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ResponseEntity<ApiError> typeMismatch(MethodArgumentTypeMismatchException e, HttpServletRequest request)
            throws MethodArgumentTypeMismatchException {
        requireApiPath(request, e);
        if ("minConfidence".equals(e.getName())) {
            return api(AnalysisService.invalidMinConfidence(String.valueOf(e.getValue())));
        }
        return api(invalidParameter(e));
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    ResponseEntity<ApiError> missingParameter(MissingServletRequestParameterException e, HttpServletRequest request)
            throws MissingServletRequestParameterException {
        requireApiPath(request, e);
        return api(ApiException.invalidParameter("Zorunlu parametre eksik: " + e.getParameterName(),
                "Parametreleri API sözleşmesinden veya /swagger-ui.html'den kontrol edin"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiError> notFound(NoResourceFoundException e, HttpServletRequest request)
            throws NoResourceFoundException {
        requireApiPath(request, e);
        return api(new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Bilinmeyen yol: " + pathOf(request),
                "Uç noktaların listesi /swagger-ui.html ve /v3/api-docs'ta"));
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> methodNotAllowed(HttpRequestMethodNotSupportedException e, HttpServletRequest request)
            throws HttpRequestMethodNotSupportedException {
        requireApiPath(request, e);
        Set<HttpMethod> supported = e.getSupportedHttpMethods();
        String hint = supported == null || supported.isEmpty() ? "Uç noktaların listesi /swagger-ui.html'de"
                : "Desteklenen metotlar: " + supported.stream().map(HttpMethod::name).sorted()
                        .collect(Collectors.joining(", "));
        ApiException error = new ApiException(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
                "Desteklenmeyen metot: " + e.getMethod() + " " + pathOf(request), hint);
        // Allow başlığı HTTP'nin gereği; Spring'in varsayılan yanıtındaki gibi korunur.
        return ResponseEntity.status(error.status()).headers(e.getHeaders()).body(error.toError());
    }

    /**
     * Beklenmeyen hata: ayrıntı ve yığın izi yalnızca loga yazılır, yanıta sızmaz. Spring'in kendi durum kodunu
     * taşıyan hataları (örn. 406, 415) sözleşmede kodu olmadığı için Spring'e bırakılır.
     */
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception e, HttpServletRequest request) throws Exception {
        requireApiPath(request, e);
        if (e instanceof ErrorResponse) {
            throw e;
        }
        log.error("Beklenmeyen hata: {} {}", request.getMethod(), pathOf(request), e);
        return api(new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", INTERNAL_ERROR_MESSAGE,
                "Sorun sürerse platform loglarına bakın"));
    }

    static ApiException invalidParameter(MethodArgumentTypeMismatchException e) {
        return ApiException.invalidParameter("Gecersiz parametre: " + e.getName(),
                "Parametrenin biçimini API sözleşmesinden kontrol edin");
    }

    /** Yeniden fırlatılan istisnayı Spring'in varsayılan çözücüleri işler. */
    private static <E extends Exception> void requireApiPath(HttpServletRequest request, E e) throws E {
        String path = pathOf(request);
        if (!path.equals(API_BASE_PATH) && !path.startsWith(API_BASE_PATH + "/")) {
            throw e;
        }
    }

    private static String pathOf(HttpServletRequest request) {
        return request.getRequestURI().substring(request.getContextPath().length());
    }
}
