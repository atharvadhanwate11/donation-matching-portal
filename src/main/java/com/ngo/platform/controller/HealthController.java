package com.ngo.platform.controller;

import com.ngo.platform.common.ApiPaths;
import com.ngo.platform.config.AppProperties;
import com.ngo.platform.dto.HealthResponse;
import org.springframework.boot.health.actuate.endpoint.CompositeHealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthDescriptor;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Liveness/readiness endpoint at {@code GET /api/v1/health}.
 *
 * <p>Delegates to Spring Boot Actuator's {@link HealthEndpoint} so database health
 * is reported through Spring's standard health indicators rather than custom code.
 */
@RestController
public class HealthController {

    private final HealthEndpoint healthEndpoint;
    private final AppProperties appProperties;

    public HealthController(HealthEndpoint healthEndpoint, AppProperties appProperties) {
        this.healthEndpoint = healthEndpoint;
        this.appProperties = appProperties;
    }

    @GetMapping(ApiPaths.HEALTH)
    public HealthResponse health() {
        HealthDescriptor health = healthEndpoint.health();
        HealthDescriptor db = (health instanceof CompositeHealthDescriptor composite)
                ? composite.getComponents().get("db")
                : null;
        String dbStatus = db != null ? db.getStatus().getCode() : "UNKNOWN";
        return new HealthResponse(appProperties.name(), health.getStatus().getCode(), dbStatus, Instant.now());
    }
}
