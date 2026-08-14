package com.ngo.platform.config;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Verifies the main datasource configuration uses env-overridable placeholders
 * with local-dev defaults (never production credentials committed).
 */
class DatasourceConfigTest {

    @Test
    void datasourceIsConfiguredFromEnvironmentVariablesWithLocalDefaults() throws Exception {
        Properties props = new Properties();
        try (var in = new ClassPathResource("application.properties").getInputStream()) {
            props.load(in);
        }

        assertEquals(
                "${DB_JDBC_URL:jdbc:postgresql://${DB_HOST:localhost}:${DB_PORT:5432}/${DB_NAME:donation_matching_dev}}",
                props.getProperty("spring.datasource.url"));
        assertEquals("${DB_USERNAME:dipanshubhat}", props.getProperty("spring.datasource.username"));
        assertEquals("${DB_PASSWORD:}", props.getProperty("spring.datasource.password"));
    }
}
