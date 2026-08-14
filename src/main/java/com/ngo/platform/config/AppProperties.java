package com.ngo.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Basic application configuration bound from {@code app.*} properties.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(String name, int defaultPageSize) {

    public AppProperties {
        if (defaultPageSize <= 0) {
            defaultPageSize = 20;
        }
    }
}
