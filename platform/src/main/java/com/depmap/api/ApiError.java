package com.depmap.api;

/** Tüm API hatalarının tek biçimi (API sözleşmesi bölüm 1). */
public record ApiError(int status, String code, String message, String hint) {
}
