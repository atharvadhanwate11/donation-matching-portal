package com.ngo.platform.common;

/**
 * Shared resource category (Phase 0 §2), used by both {@code Donation} and
 * {@code Request}. Lives in the shared {@code common} package so both domains
 * (and Dev2's matching screen) serialize identical values.
 */
public enum Category {
    FOOD,
    MEDICAL,
    CLOTHING,
    MONETARY,
    OTHER
}
