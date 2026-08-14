package com.ngo.platform.request.entity;

/**
 * Request lifecycle (Phase 0 §8). Dev1 owns OPEN→CANCELLED; Dev2 derives
 * PARTIALLY_FULFILLED/FULFILLED from allocation counters.
 */
public enum RequestStatus {
    OPEN,
    PARTIALLY_FULFILLED,
    FULFILLED,
    CANCELLED
}
