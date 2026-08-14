package com.ngo.platform.user.entity;

/**
 * Fixed account roles (Phase 0 §2). Single role per account; join table only if
 * multi-role is ever required (Phase 0 §17.1).
 */
public enum UserRole {
    DONOR,
    ACCEPTOR,
    ADMIN
}
