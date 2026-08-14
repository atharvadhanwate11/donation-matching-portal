package com.ngo.platform.common;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies the Flyway migration produced the expected PostgreSQL-shaped schema
 * (run against H2 in PostgreSQL mode). Confirms tables, foreign keys, CHECK
 * constraints, unique constraints, and indexes exist as designed in V2.
 */
@SpringBootTest
@ActiveProfiles("test")
class DatabaseSchemaTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void flywayCreatedAllDomainTables() {
        List<String> tables = jdbc.queryForList(
                "SELECT UPPER(table_name) FROM information_schema.tables", String.class);
        assertTrue(tables.containsAll(List.of(
                "USERS", "DONATIONS", "REQUESTS", "MATCHES", "ALLOCATIONS")));
    }

    @Test
    void foreignKeysConnectAllocationToDonationRequestAndMatch() {
        int fks = countConstraints("ALLOCATIONS", "FOREIGN KEY");
        assertEquals(3, fks);
        assertEquals(1, countConstraints("DONATIONS", "FOREIGN KEY"));
        assertEquals(1, countConstraints("REQUESTS", "FOREIGN KEY"));
        assertEquals(2, countConstraints("MATCHES", "FOREIGN KEY"));
    }

    @Test
    void usersEmailIsUnique() {
        assertEquals(1, countConstraints("USERS", "UNIQUE"));
    }

    @Test
    void quantityChecksProtectCounters() {
        assertTrue(hasCheck("DONATIONS", "CHK_DONATIONS_QUANTITY_POSITIVE"));
        assertTrue(hasCheck("DONATIONS", "CHK_DONATIONS_ALLOCATED_NON_NEGATIVE"));
        assertTrue(hasCheck("DONATIONS", "CHK_DONATIONS_ALLOCATED_NOT_EXCEED"));
        assertTrue(hasCheck("REQUESTS", "CHK_REQUESTS_QUANTITY_POSITIVE"));
        assertTrue(hasCheck("ALLOCATIONS", "CHK_ALLOCATIONS_QUANTITY_POSITIVE"));
    }

    @Test
    void statusAndVocabularyChecksEnforceEnumValues() {
        assertTrue(hasCheck("USERS", "CHK_USERS_ROLE"));
        assertTrue(hasCheck("DONATIONS", "CHK_DONATIONS_CATEGORY"));
        assertTrue(hasCheck("DONATIONS", "CHK_DONATIONS_CONDITION"));
        assertTrue(hasCheck("DONATIONS", "CHK_DONATIONS_STATUS"));
        assertTrue(hasCheck("REQUESTS", "CHK_REQUESTS_URGENCY"));
        assertTrue(hasCheck("REQUESTS", "CHK_REQUESTS_STATUS"));
        assertTrue(hasCheck("MATCHES", "CHK_MATCHES_STATUS"));
        assertTrue(hasCheck("ALLOCATIONS", "CHK_ALLOCATIONS_STATUS"));
    }

    @Test
    void queryIndexesExist() {
        assertTrue(hasIndex("DONATIONS", "IDX_DONATIONS_DONOR_ID"));
        assertTrue(hasIndex("DONATIONS", "IDX_DONATIONS_STATUS"));
        assertTrue(hasIndex("DONATIONS", "IDX_DONATIONS_CATEGORY"));
        assertTrue(hasIndex("REQUESTS", "IDX_REQUESTS_ACCEPTOR_ID"));
        assertTrue(hasIndex("REQUESTS", "IDX_REQUESTS_STATUS"));
        assertTrue(hasIndex("REQUESTS", "IDX_REQUESTS_URGENCY"));
        assertTrue(hasIndex("MATCHES", "IDX_MATCHES_REQUEST_ID"));
        assertTrue(hasIndex("ALLOCATIONS", "IDX_ALLOCATIONS_DONATION_ID"));
        assertTrue(hasIndex("ALLOCATIONS", "IDX_ALLOCATIONS_REQUEST_ID"));
        assertTrue(hasIndex("ALLOCATIONS", "IDX_ALLOCATIONS_STATUS"));
    }

    private int countConstraints(String table, String type) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.table_constraints "
                        + "WHERE UPPER(table_name) = ? AND constraint_type = ?",
                Integer.class, table, type);
    }

    private boolean hasCheck(String table, String name) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.table_constraints "
                        + "WHERE UPPER(table_name) = ? AND constraint_type = 'CHECK' AND UPPER(constraint_name) = ?",
                Integer.class, table, name) > 0;
    }

    private boolean hasIndex(String table, String name) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM information_schema.indexes "
                        + "WHERE UPPER(table_name) = ? AND UPPER(index_name) = ?",
                Integer.class, table, name) > 0;
    }
}
