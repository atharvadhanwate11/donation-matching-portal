package com.ngo.platform.dto;

import java.time.Instant;

/**
 * Response body for {@code GET /api/v1/health}.
 */
public record HealthResponse(String service, String status, String database, Instant timestamp) {
}
