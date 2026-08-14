package com.ngo.platform.request.entity;

/**
 * Request urgency (Phase 0 §2): a field that informs admin review ordering,
 * not a status.
 */
public enum RequestUrgency {
    LOW,
    MEDIUM,
    CRITICAL
}
