package com.ngo.platform.common;

/**
 * Machine-readable error codes used in the shared error envelope ({@code error} field).
 * Values are serialized as uppercase strings, e.g. {@code VALIDATION_ERROR}.
 */
public enum ErrorCode {

    BAD_REQUEST,
    UNAUTHORIZED,
    FORBIDDEN,
    NOT_FOUND,
    CONFLICT,
    VALIDATION_ERROR,
    INTERNAL_ERROR
}
