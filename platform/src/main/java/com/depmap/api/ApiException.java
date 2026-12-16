package com.depmap.api;

import java.util.Objects;
import org.springframework.http.HttpStatus;

/** API'nin bilinçli olarak döndürdüğü hata; {@link ApiExceptionHandler} {@link ApiError}'a çevirir. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final String hint;

    public ApiException(HttpStatus status, String code, String message, String hint) {
        super(message);
        this.status = Objects.requireNonNull(status, "status");
        this.code = Objects.requireNonNull(code, "code");
        this.hint = hint;
    }

    public static ApiException invalidParameter(String message, String hint) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PARAMETER", message, hint);
    }

    public static ApiException serviceNotFound(String message, String hint) {
        return new ApiException(HttpStatus.NOT_FOUND, "SERVICE_NOT_FOUND", message, hint);
    }

    public static ApiException endpointNotFound(String message, String hint) {
        return new ApiException(HttpStatus.NOT_FOUND, "ENDPOINT_NOT_FOUND", message, hint);
    }

    public static ApiException graphNotReady(String message, String hint) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "GRAPH_NOT_READY", message, hint);
    }

    public static ApiException ingestRunning(String message, String hint) {
        return new ApiException(HttpStatus.CONFLICT, "INGEST_RUNNING", message, hint);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String hint() {
        return hint;
    }

    public ApiError toError() {
        return new ApiError(status.value(), code, getMessage(), hint);
    }
}
