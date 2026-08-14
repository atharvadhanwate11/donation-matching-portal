package com.ngo.platform.donation.entity;

/**
 * Donation lifecycle (Phase 0 §8). Dev1 owns AVAILABLE→CANCELLED/REJECTED/EXPIRED;
 * Dev2 derives PARTIALLY_ALLOCATED/FULLY_ALLOCATED from allocation counters.
 */
public enum DonationStatus {
    AVAILABLE,
    PARTIALLY_ALLOCATED,
    FULLY_ALLOCATED,
    CANCELLED,
    REJECTED,
    EXPIRED
}
