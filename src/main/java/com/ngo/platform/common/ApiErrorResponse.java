package com.ngo.platform.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.http.HttpStatus;

import java.time.Instant;
import java.util.List;

/**
 * Shared error envelope defined in Phase 0:
 *
 * <pre>{@code
 * { "timestamp": "...", "status": 422, "error": "VALIDATION_ERROR",
 *   "message": "...", "fieldErrors": [ { "field": "quantity", "message": "..." } ] }
 * }</pre>
 *
 * {@code fieldErrors} is present only for validation errors (422).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        List<ApiFieldError> fieldErrors) {

    public static ApiErrorResponse of(HttpStatus status, ErrorCode code, String message) {
        return new ApiErrorResponse(Instant.now(), status.value(), code.name(), message, null);
    }

    public static ApiErrorResponse validation(HttpStatus status, String message, List<ApiFieldError> fieldErrors) {
        return new ApiErrorResponse(Instant.now(), status.value(), ErrorCode.VALIDATION_ERROR.name(), message, fieldErrors);
    }
}
