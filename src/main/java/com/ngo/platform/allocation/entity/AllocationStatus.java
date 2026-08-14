package com.ngo.platform.allocation.entity;

/**
 * Allocation fulfillment lifecycle (Phase 0 §8). Fulfillment is NOT a separate
 * entity; it is this state machine on Allocation. Dev2-owned.
 */
public enum AllocationStatus {
    PLEDGED,
    MATCHED,
    IN_TRANSIT,
    DELIVERED,
    CANCELLED
}
