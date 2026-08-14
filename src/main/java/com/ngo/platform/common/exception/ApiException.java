package com.ngo.platform.common.exception;

import com.ngo.platform.common.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * Base for application-level exceptions that map to the shared error envelope
 * with an explicit HTTP status and machine-readable error code.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final ErrorCode code;

    public ApiException(HttpStatus status, ErrorCode code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public ErrorCode getCode() {
        return code;
    }
}
