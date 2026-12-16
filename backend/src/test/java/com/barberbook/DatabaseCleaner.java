package com.barberbook;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Empties every application table.
 * Rule: a test class that commits real transactions (instead of rolling back) calls this in BOTH
 * {@code @BeforeEach} and {@code @AfterEach}. Before = start clean; after = don't break the next test.
 * Test order is not fixed, so a test that only cleans "before" can still pollute a rollback test.
 */
public final class DatabaseCleaner {

    private DatabaseCleaner() {
    }

    public static void truncateAll(JdbcTemplate jdbc) {
        jdbc.execute("""
                TRUNCATE TABLE idempotency_keys, walkin_queue, waitlist_entries, bookings,
                               barber_time_off, barber_breaks, barber_shifts, services, barbers,
                               shops, users
                RESTART IDENTITY CASCADE
                """);
    }
}
