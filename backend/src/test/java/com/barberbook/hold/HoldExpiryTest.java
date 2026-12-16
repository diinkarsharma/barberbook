package com.barberbook.hold;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.booking.BookingEvents;
import com.barberbook.booking.BookingStatus;
import com.barberbook.idempotency.IdempotencyFilter;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Both expiry paths against real Redis and Postgres.
 * Holds really last 5 minutes, so each test makes a hold "due" by moving hold_expires_at into the past
 * (and, for the Redis path, by shortening the Redis TTL to one second).
 */
@IntegrationTest
@RecordApplicationEvents
class HoldExpiryTest {

    private static final String TEN_AM = "2030-01-14T04:30:00Z";
    private static final String ELEVEN_AM = "2030-01-14T05:30:00Z";

    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;
    @Autowired HoldSweeper sweeper;
    @Autowired ApplicationEvents events;

    long barberId;
    long serviceId;
    String ravi;
    String priya;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
        long owner = user("owner", "OWNER");
        long barberUser = user("arjun", "BARBER");
        ravi = tokens.issue(user("ravi", "CUSTOMER"), Role.CUSTOMER, "Ravi").value();
        priya = tokens.issue(user("priya", "CUSTOMER"), Role.CUSTOMER, "Priya").value();
        long shop = jdbc.queryForObject("INSERT INTO shops (owner_id, name) VALUES (?, 'Fade Factory') RETURNING id",
                Long.class, owner);
        barberId = jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) VALUES (?, ?, 'Arjun') "
                + "RETURNING id", Long.class, shop, barberUser);
        serviceId = jdbc.queryForObject("INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                + "VALUES (?, 'Haircut', 30, 'Rs 300') RETURNING id", Long.class, shop);
        jdbc.update("INSERT INTO barber_shifts (barber_id, day_of_week, start_time, end_time) VALUES (?, 1, '10:00', '13:00')",
                barberId);
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
    }

    // ----- path 1: Redis key-expiry event -----

    @Test
    void redisExpiryEventMarksTheHoldExpired() {
        long id = hold(ravi);
        makeDueInDatabase(id);
        redis.expire(HoldKeys.forBooking(id), Duration.ofSeconds(1));     // the timer now runs out in 1 s

        assertThat(waitForStatus(id, "EXPIRED", Duration.ofSeconds(10))).isEqualTo("EXPIRED");
        assertThat(redis.hasKey(HoldKeys.forBooking(id))).isFalse();
    }

    @Test
    void redisEventForAHoldThatIsNotDueYetChangesNothing() throws InterruptedException {
        long id = hold(ravi);
        // Redis fires early (TTL cut to 1 s), but the database says the hold runs for ~5 more minutes.
        redis.expire(HoldKeys.forBooking(id), Duration.ofSeconds(1));

        waitUntil(() -> !redis.hasKey(HoldKeys.forBooking(id)), Duration.ofSeconds(10));
        Thread.sleep(500);                                                 // give the listener time to run
        assertThat(status(id)).isEqualTo("HELD");
    }

    @Test
    void redisEventAfterConfirmChangesNothing() throws InterruptedException {
        long id = hold(ravi);
        // Confirm, then put a timer back as if the delete-after-confirm had failed.
        assertThat(confirm(ravi, id)).hasStatusOk();
        makeDueInDatabase(id);
        redis.opsForValue().set(HoldKeys.forBooking(id), Long.toString(id), Duration.ofSeconds(1));

        waitUntil(() -> !redis.hasKey(HoldKeys.forBooking(id)), Duration.ofSeconds(10));
        Thread.sleep(500);
        assertThat(status(id)).isEqualTo("CONFIRMED");
    }

    // ----- path 2: the sweeper -----

    @Test
    void sweeperExpiresHoldsWhoseRedisEventWasMissed() {
        long id = hold(ravi);
        redis.delete(HoldKeys.forBooking(id));                             // the event will never come
        makeDueInDatabase(id);

        assertThat(sweeper.sweep()).isEqualTo(1);

        assertThat(status(id)).isEqualTo("EXPIRED");
        assertThat(events.stream(BookingEvents.SlotFreed.class))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.bookingId()).isEqualTo(id);
                    assertThat(e.newStatus()).isEqualTo(BookingStatus.EXPIRED);
                });
    }

    @Test
    void sweeperLeavesHoldsThatAreNotDueAndConfirmedBookingsAlone() {
        long notDue = hold(ravi);
        long confirmed = hold(priya, ELEVEN_AM);
        assertThat(confirm(priya, confirmed)).hasStatusOk();
        makeDueInDatabase(confirmed);

        assertThat(sweeper.sweep()).isZero();

        assertThat(status(notDue)).isEqualTo("HELD");
        assertThat(status(confirmed)).isEqualTo("CONFIRMED");
    }

    @Test
    void sweeperHandlesManyDueHoldsInBatches() {
        long customer = jdbc.queryForObject("SELECT id FROM users WHERE email = 'ravi@test.local'", Long.class);
        // 250 due holds, one per 30-minute slot on consecutive days, inserted directly.
        for (int i = 0; i < 250; i++) {
            jdbc.update("""
                    INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at, status, hold_expires_at)
                    VALUES (?, ?, ?, timestamptz '2030-02-01 04:30Z' + (? * interval '1 day'),
                            timestamptz '2030-02-01 05:00Z' + (? * interval '1 day'), 'HELD', now() - interval '1 minute')
                    """, barberId, customer, serviceId, i, i);
        }

        assertThat(sweeper.sweep()).isEqualTo(250);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE status = 'HELD'", Integer.class)).isZero();
    }

    // ----- what expiry means for customers -----

    @Test
    void expiredHoldCannotBeConfirmedAndTheSlotIsFreeAgain() {
        long id = hold(ravi);
        makeDueInDatabase(id);
        sweeper.sweep();

        MvcTestResult lateConfirm = confirm(ravi, id);
        assertThat(lateConfirm).hasStatus(HttpStatus.CONFLICT);
        assertThat(lateConfirm).bodyJson().extractingPath("$.code").isEqualTo("BOOKING_STATE_CONFLICT");

        assertThat(holdResult(priya)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void sweepingTwiceIsHarmless() {
        long id = hold(ravi);
        makeDueInDatabase(id);

        assertThat(sweeper.sweep()).isEqualTo(1);
        assertThat(sweeper.sweep()).isZero();
        assertThat(status(id)).isEqualTo("EXPIRED");
    }

    // ----- helpers -----

    private long hold(String token) {
        return hold(token, TEN_AM);
    }

    private long hold(String token, String start) {
        MvcTestResult result = holdResult(token, start);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        String json = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(json, "$.bookingId")).longValue();
    }

    private MvcTestResult holdResult(String token) {
        return holdResult(token, TEN_AM);
    }

    private MvcTestResult holdResult(String token, String start) {
        return mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"barberId": %d, "serviceId": %d, "start": "%s"}""".formatted(barberId, serviceId, start))
                .exchange();
    }

    private MvcTestResult confirm(String token, long id) {
        return mvc.post().uri("/api/v1/bookings/" + id + "/confirm")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                .exchange();
    }

    private void makeDueInDatabase(long id) {
        jdbc.update("UPDATE bookings SET hold_expires_at = now() - interval '1 second' WHERE id = ?", id);
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, id);
    }

    /** Polls the database until the status matches or the timeout passes; returns the last status seen. */
    private String waitForStatus(long id, String expected, Duration timeout) {
        waitUntil(() -> expected.equals(status(id)), timeout);
        return status(id);
    }

    private static void waitUntil(Supplier<Boolean> condition, Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.get() && System.nanoTime() < deadline) {
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private long user(String handle, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", handle, role);
    }
}
