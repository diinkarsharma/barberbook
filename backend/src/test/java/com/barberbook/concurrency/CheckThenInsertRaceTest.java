package com.barberbook.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.common.error.SqlStates;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Side-by-side proof of WHY we rely on the database constraint.
 *
 * Both tests force the worst possible timing with a barrier: every transaction runs its "is it free?" SELECT,
 * then all of them wait at the barrier, then all of them INSERT. This is exactly the Ravi/Priya timeline,
 * made to happen every time instead of only by bad luck under load.
 *
 *   1. Plain table, no constraint:   every transaction saw "free" and inserted -> 8 overlapping rows.
 *   2. Real bookings table:          same timing -> 1 row; the other 7 are refused with 23P01 (slot taken)
 *                                    or, sometimes, 40P01 (deadlock victim). Never a second booking.
 * Test 2 uses raw SQL on purpose, without the app's BookingLocks, to show the bare constraint.
 */
@IntegrationTest
class CheckThenInsertRaceTest {

    /** Each transaction holds a connection while waiting at the barrier; stay below the pool size (10). */
    private static final int THREADS = 8;
    private static final Timestamp START = Timestamp.from(Instant.parse("2030-01-14T04:30:00Z"));
    private static final Timestamp END = Timestamp.from(Instant.parse("2030-01-14T05:00:00Z"));

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    @BeforeEach
    @AfterEach
    void cleanUp() {
        jdbc.execute("DROP TABLE IF EXISTS naive_bookings");
        DatabaseCleaner.truncateAll(jdbc);
    }

    @Test
    void checkThenInsertWithoutAConstraintDoubleBooks() throws Exception {
        jdbc.execute("""
                CREATE TABLE naive_bookings (
                    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
                    barber_id BIGINT      NOT NULL,
                    start_at  TIMESTAMPTZ NOT NULL,
                    end_at    TIMESTAMPTZ NOT NULL)
                """);
        CyclicBarrier everyoneHasChecked = new CyclicBarrier(THREADS);

        runInParallel(() -> tx.executeWithoutResult(status -> {
            Integer clashes = jdbc.queryForObject(
                    "SELECT count(*) FROM naive_bookings WHERE barber_id = 1 AND start_at < ? AND end_at > ?",
                    Integer.class, END, START);
            await(everyoneHasChecked);                       // all checked, nobody inserted yet
            if (clashes == 0) {
                jdbc.update("INSERT INTO naive_bookings (barber_id, start_at, end_at) VALUES (1, ?, ?)", START, END);
            }
        }));

        int rows = jdbc.queryForObject("SELECT count(*) FROM naive_bookings", Integer.class);
        System.out.printf("%n[CheckThenInsertRaceTest] no constraint: %d transactions -> %d bookings for ONE slot%n",
                THREADS, rows);
        assertThat(rows).isEqualTo(THREADS);
    }

    @Test
    void sameTimingAgainstTheExclusionConstraintGivesOneBooking() throws Exception {
        long[] ids = createBarberAndCustomers();
        long barberId = ids[0];
        long serviceId = ids[1];
        CyclicBarrier everyoneHasChecked = new CyclicBarrier(THREADS);
        AtomicInteger rejected = new AtomicInteger();
        AtomicInteger deadlockVictims = new AtomicInteger();
        AtomicInteger nextCustomer = new AtomicInteger(2);

        runInParallel(() -> {
            long customerId = ids[nextCustomer.getAndIncrement()];
            try {
                tx.executeWithoutResult(status -> {
                    Integer clashes = jdbc.queryForObject("""
                            SELECT count(*) FROM bookings WHERE barber_id = ? AND status IN ('HELD', 'CONFIRMED')
                              AND slot && tstzrange(?, ?, '[)')""", Integer.class, barberId, START, END);
                    await(everyoneHasChecked);
                    if (clashes == 0) {
                        jdbc.update("""
                                INSERT INTO bookings (barber_id, customer_id, service_id, start_at, end_at,
                                                      status, hold_expires_at)
                                VALUES (?, ?, ?, ?, ?, 'HELD', now() + interval '5 minutes')""",
                                barberId, customerId, serviceId, START, END);
                    }
                });
            } catch (DataIntegrityViolationException e) {
                assertThat(SqlStates.of(e)).isEqualTo(SqlStates.EXCLUSION_VIOLATION);
                rejected.incrementAndGet();
            } catch (PessimisticLockingFailureException e) {
                // Raw SQL here has no BookingLocks, so two clashing inserts can deadlock inside the constraint
                // check. Postgres aborts one (40P01). It is still refused: that's the point.
                assertThat(SqlStates.of(e)).isEqualTo("40P01");
                deadlockVictims.incrementAndGet();
            }
        });

        int rows = jdbc.queryForObject("SELECT count(*) FROM bookings", Integer.class);
        System.out.printf("[CheckThenInsertRaceTest] with no_overlap: %d transactions -> %d booking, "
                        + "%d rejected (23P01), %d deadlock victims (40P01)%n%n",
                THREADS, rows, rejected.get(), deadlockVictims.get());
        assertThat(rows).isEqualTo(1);
        assertThat(rejected.get() + deadlockVictims.get()).isEqualTo(THREADS - 1);
    }

    // ----- helpers -----

    /** Runs the task on THREADS threads at once and rethrows the first failure. */
    private static void runInParallel(Runnable task) throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(THREADS)) {
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(task));
            }
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        }
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Threads did not meet at the barrier", e);
        }
    }

    /** Returns [barberId, serviceId, customer1 ... customerN]. */
    private long[] createBarberAndCustomers() {
        long owner = jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) "
                + "VALUES ('owner@test.local', 'x', 'Owner', 'OWNER') RETURNING id", Long.class);
        long barberUser = jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) "
                + "VALUES ('arjun@test.local', 'x', 'Arjun', 'BARBER') RETURNING id", Long.class);
        long shop = jdbc.queryForObject(
                "INSERT INTO shops (owner_id, name) VALUES (?, 'Fade Factory') RETURNING id", Long.class, owner);
        long[] ids = new long[2 + THREADS];
        ids[0] = jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) "
                + "VALUES (?, ?, 'Arjun') RETURNING id", Long.class, shop, barberUser);
        ids[1] = jdbc.queryForObject("INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                + "VALUES (?, 'Haircut', 30, 'Rs 300') RETURNING id", Long.class, shop);
        for (int i = 0; i < THREADS; i++) {
            ids[2 + i] = jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) "
                    + "VALUES (?, 'x', ?, 'CUSTOMER') RETURNING id", Long.class, "c" + i + "@test.local", "C" + i);
        }
        return ids;
    }
}
