package com.barberbook.booking;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Postgres advisory locks: named locks that protect nothing by themselves; the app decides what they mean.
 * "_xact_" = released automatically when the transaction commits or rolls back, so they can't leak.
 *
 * Why: two transactions inserting overlapping bookings at the same moment can deadlock inside the exclusion
 * constraint check (each waits for the other's uncommitted index entry; Postgres kills one after 1 s with 40P01).
 * Taking this lock first makes writers for the same barber go one at a time. The no_overlap constraint is
 * still the guarantee; the lock only removes the deadlock and the 1-second stalls.
 * Cost: bookings for ONE barber are serialised for a few milliseconds each. Other barbers are unaffected.
 */
@Component
public class BookingLocks {

    /** First half of the two-part advisory lock key: a namespace, so other features can use other numbers. */
    private static final int BARBER_BOOKINGS = 1;

    private final JdbcTemplate jdbc;

    public BookingLocks(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Must be called inside a transaction. Waits until no other transaction holds the lock for this barber. */
    public void lockBarberForBooking(long barberId) {
        jdbc.query("SELECT pg_advisory_xact_lock(?, ?)", rs -> null, BARBER_BOOKINGS, Math.toIntExact(barberId));
    }
}
