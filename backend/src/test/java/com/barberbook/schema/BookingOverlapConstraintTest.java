package com.barberbook.schema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.barberbook.IntegrationTest;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Proves the database itself refuses double bookings, with no Java business logic involved.
 * Each test runs in a transaction that is rolled back afterwards, so tests don't see each other's rows.
 */
@IntegrationTest
@Transactional
class BookingOverlapConstraintTest {

    /** PostgreSQL error code for "exclusion constraint violated". */
    private static final String EXCLUSION_VIOLATION = "23P01";
    /** PostgreSQL error code for "check constraint violated". */
    private static final String CHECK_VIOLATION = "23514";

    @Autowired
    JdbcTemplate jdbc;

    long customerId;
    long serviceId;
    long barberA;
    long barberB;

    @BeforeEach
    void createShopWithTwoBarbers() {
        long ownerId = insertUser("owner@test.local", "OWNER");
        customerId = insertUser("customer@test.local", "CUSTOMER");
        long shopId = jdbc.queryForObject(
                "INSERT INTO shops (owner_id, name) VALUES (?, 'Test Shop') RETURNING id",
                Long.class, ownerId);
        serviceId = jdbc.queryForObject(
                "INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                        + "VALUES (?, 'Haircut', 30, '₹300') RETURNING id",
                Long.class, shopId);
        barberA = insertBarber(shopId, insertUser("a@test.local", "BARBER"), "Arjun");
        barberB = insertBarber(shopId, insertUser("b@test.local", "BARBER"), "Bala");
    }

    @Test
    void overlappingActiveBookingsForSameBarberAreRejected() {
        insertBooking(barberA, "10:00", "10:30", "CONFIRMED");

        assertThatThrownBy(() -> insertBooking(barberA, "10:15", "10:45", "HELD"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo(EXCLUSION_VIOLATION));
    }

    @Test
    void identicalSlotTwiceIsRejected() {
        insertBooking(barberA, "10:00", "10:30", "HELD");

        assertThatThrownBy(() -> insertBooking(barberA, "10:00", "10:30", "HELD"))
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo(EXCLUSION_VIOLATION));
    }

    @Test
    void touchingBookingsAreAllowedBecauseEndIsExclusive() {
        insertBooking(barberA, "10:00", "10:30", "CONFIRMED");
        insertBooking(barberA, "10:30", "11:00", "CONFIRMED");

        assertThat(countActive(barberA)).isEqualTo(2);
    }

    @Test
    void sameTimeWithDifferentBarbersIsAllowed() {
        insertBooking(barberA, "10:00", "10:30", "CONFIRMED");
        insertBooking(barberB, "10:00", "10:30", "CONFIRMED");

        assertThat(countActive(barberA)).isEqualTo(1);
        assertThat(countActive(barberB)).isEqualTo(1);
    }

    @Test
    void cancelledAndExpiredBookingsDoNotBlockTheSlot() {
        insertBooking(barberA, "10:00", "10:30", "CANCELLED");
        insertBooking(barberA, "10:00", "10:30", "EXPIRED");
        insertBooking(barberA, "10:00", "10:30", "HELD");

        assertThat(countActive(barberA)).isEqualTo(1);
    }

    @Test
    void reactivatingACancelledBookingIntoAnOverlapIsRejected() {
        long cancelled = insertBooking(barberA, "10:00", "10:30", "CANCELLED");
        insertBooking(barberA, "10:00", "10:30", "CONFIRMED");

        assertThatThrownBy(() -> jdbc.update(
                "UPDATE bookings SET status = 'CONFIRMED' WHERE id = ?", cancelled))
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo(EXCLUSION_VIOLATION));
    }

    @Test
    void slotRangeIsGeneratedFromStartAndEndWithHalfOpenBounds() {
        long id = insertBooking(barberA, "10:00", "10:30", "CONFIRMED");

        Boolean ok = jdbc.queryForObject(
                "SELECT slot = tstzrange(start_at, end_at, '[)') "
                        + "AND lower_inc(slot) AND NOT upper_inc(slot) FROM bookings WHERE id = ?",
                Boolean.class, id);
        assertThat(ok).isTrue();
    }

    @Test
    void heldBookingWithoutExpiryIsRejected() {
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at, status) "
                        + "VALUES (?, ?, ?, ?, ?, 'HELD')",
                barberA, customerId, serviceId, at("12:00"), at("12:30")))
                .satisfies(e -> assertThat(sqlState(e)).isEqualTo(CHECK_VIOLATION));
    }

    @Test
    void endBeforeStartIsRejected() {
        assertThatThrownBy(() -> insertBooking(barberA, "11:00", "10:00", "CONFIRMED"))
                .satisfies(e -> assertThat(sqlState(e)).isIn(CHECK_VIOLATION, "22000"));
    }

    // ----- helpers -----

    private long insertUser(String email, String role) {
        return jdbc.queryForObject(
                "INSERT INTO users (email, password_hash, name, role) "
                        + "VALUES (?, 'not-a-real-hash', ?, ?) RETURNING id",
                Long.class, email, email, role);
    }

    private long insertBarber(long shopId, long userId, String name) {
        return jdbc.queryForObject(
                "INSERT INTO barbers (shop_id, user_id, display_name) VALUES (?, ?, ?) RETURNING id",
                Long.class, shopId, userId, name);
    }

    private long insertBooking(long barberId, String start, String end, String status) {
        return jdbc.queryForObject(
                "INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at, status, hold_expires_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id",
                Long.class, barberId, customerId, serviceId, at(start), at(end), status,
                Timestamp.from(Instant.parse("2030-01-15T09:00:00Z")));
    }

    private int countActive(long barberId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM bookings WHERE barber_id = ? AND status IN ('HELD', 'CONFIRMED')",
                Integer.class, barberId);
    }

    /** A fixed future day, in UTC, so tests never depend on today's date. */
    private static Timestamp at(String hhmm) {
        return Timestamp.from(Instant.parse("2030-01-15T" + hhmm + ":00Z"));
    }

    /** Walks the exception chain to find the SQL error code PostgreSQL sent back. */
    private static String sqlState(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && sql.getSQLState() != null) {
                return sql.getSQLState();
            }
        }
        return null;
    }
}
