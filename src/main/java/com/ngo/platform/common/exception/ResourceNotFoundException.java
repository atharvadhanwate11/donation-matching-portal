package com.ngo.platform.common.exception;

import com.ngo.platform.common.ErrorCode;
import org.springframework.http.HttpStatus;

/**
 * 404 foundation exception. Domain services throw this with their resource name and id.
 */
public class ResourceNotFoundException extends ApiException {

    public ResourceNotFoundException(String resource, Long id) {
        super(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, "%s with id %d not found".formatted(resource, id));
    }

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, ErrorCode.NOT_FOUND, message);
    }
}
