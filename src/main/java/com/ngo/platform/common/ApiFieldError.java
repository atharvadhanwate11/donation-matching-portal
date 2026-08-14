package com.ngo.platform.common;

/**
 * Single field-level validation problem inside {@code fieldErrors}.
 */
public record ApiFieldError(String field, String message) {
}
