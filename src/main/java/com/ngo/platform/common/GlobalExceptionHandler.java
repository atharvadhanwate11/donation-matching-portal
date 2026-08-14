package com.ngo.platform.common;

import com.ngo.platform.common.exception.ApiException;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/**
 * Global error handler: maps exceptions to the shared error envelope ({@link ApiErrorResponse}).
 * Owned by Dev1 as the API contract lead. No domain-specific logic lives here.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiErrorResponse> handleApiException(ApiException ex) {
        return respond(ex.getStatus(), ApiErrorResponse.of(ex.getStatus(), ex.getCode(), ex.getMessage()));
    }

    @ExceptionHandler(BindException.class)
    ResponseEntity<ApiErrorResponse> handleBinding(BindException ex) {
        List<ApiFieldError> fieldErrors = ex.getBindingResult().getFieldErrors().stream()
                .map(fe -> new ApiFieldError(fe.getField(), fe.getDefaultMessage()))
                .toList();
        return respond(HttpStatus.UNPROCESSABLE_ENTITY,
                ApiErrorResponse.validation(HttpStatus.UNPROCESSABLE_ENTITY, "Validation failed", fieldErrors));
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ApiErrorResponse> handleConstraintViolation(ConstraintViolationException ex) {
        List<ApiFieldError> fieldErrors = ex.getConstraintViolations().stream()
                .map(v -> new ApiFieldError(v.getPropertyPath().toString(), v.getMessage()))
                .toList();
        return respond(HttpStatus.UNPROCESSABLE_ENTITY,
                ApiErrorResponse.validation(HttpStatus.UNPROCESSABLE_ENTITY, "Validation failed", fieldErrors));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ApiErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return respond(HttpStatus.BAD_REQUEST,
                ApiErrorResponse.of(HttpStatus.BAD_REQUEST, ErrorCode.BAD_REQUEST, "Malformed JSON request body"));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiErrorResponse> handleBadRequest(Exception ex) {
        return respond(HttpStatus.BAD_REQUEST,
                ApiErrorResponse.of(HttpStatus.BAD_REQUEST, ErrorCode.BAD_REQUEST, ex.getMessage()));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ResponseEntity<ApiErrorResponse> handleNoResource(NoResourceFoundException ex) {
        return respond(HttpStatus.NOT_FOUND,
                ApiErrorResponse.of(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "Resource not found"));
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<ApiErrorResponse> handleOptimisticLock(OptimisticLockingFailureException ex) {
        // Phase 9 uses @Version optimistic locking on quantity counters; 409 per Phase 0.
        return respond(HttpStatus.CONFLICT,
                ApiErrorResponse.of(HttpStatus.CONFLICT, ErrorCode.CONFLICT, "Concurrent update conflict; please retry"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ApiErrorResponse> handleAccessDenied(AccessDeniedException ex) {
        return respond(HttpStatus.FORBIDDEN,
                ApiErrorResponse.of(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN, "Access denied"));
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiErrorResponse> handleAuthentication(AuthenticationException ex) {
        return respond(HttpStatus.UNAUTHORIZED,
                ApiErrorResponse.of(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED, "Authentication required"));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiErrorResponse> handleGeneric(Exception ex) {
        // Stack trace stays server-side; the response never leaks internals or sensitive data.
        log.error("Unhandled exception", ex);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR,
                ApiErrorResponse.of(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR, "Internal server error"));
    }

    private static ResponseEntity<ApiErrorResponse> respond(HttpStatus status, ApiErrorResponse body) {
        return ResponseEntity.status(status).body(body);
    }
}
