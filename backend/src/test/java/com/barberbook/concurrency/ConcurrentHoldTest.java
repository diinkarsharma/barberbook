package com.barberbook.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.hold.HoldKeys;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * THE headline test: 1,000 different customers send POST /api/v1/holds for the SAME barber and the SAME
 * time, released at the same instant, over real HTTP to a real Tomcat, against real PostgreSQL.
 * Expected: exactly 1 x 201, 999 x 409 SLOT_TAKEN, and 0 overlapping rows in the database.
 */
@IntegrationTest
class ConcurrentHoldTest {

    private static final int REQUESTS = 1_000;
    /** Monday 14 Jan 2030, 10:00 in Asia/Kolkata. */
    private static final Instant SLOT_START = Instant.parse("2030-01-14T04:30:00Z");

    @Value("${local.server.port}") int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;

    long barberId;
    long serviceId;
    List<String> customerTokens;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);

        long ownerId = jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) "
                + "VALUES ('owner@test.local', 'x', 'Owner', 'OWNER') RETURNING id", Long.class);
        long barberUser = jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) "
                + "VALUES ('arjun@test.local', 'x', 'Arjun', 'BARBER') RETURNING id", Long.class);
        long shopId = jdbc.queryForObject(
                "INSERT INTO shops (owner_id, name) VALUES (?, 'Fade Factory') RETURNING id", Long.class, ownerId);
        barberId = jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) "
                + "VALUES (?, ?, 'Arjun') RETURNING id", Long.class, shopId, barberUser);
        serviceId = jdbc.queryForObject("INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                + "VALUES (?, 'Haircut', 30, 'Rs 300') RETURNING id", Long.class, shopId);
        jdbc.update("INSERT INTO barber_shifts (barber_id, day_of_week, start_time, end_time) "
                + "VALUES (?, 1, '10:00', '13:00')", barberId);

        // 1,000 different customers, so the per-customer hold cap never gets in the way.
        jdbc.batchUpdate("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, 'CUSTOMER')",
                IntStream.range(0, REQUESTS)
                        .mapToObj(i -> new Object[] {"customer" + i + "@test.local", "Customer " + i})
                        .toList());
        customerTokens = jdbc.queryForList("SELECT id FROM users WHERE role = 'CUSTOMER' ORDER BY id", Long.class)
                .stream()
                .map(id -> tokens.issue(id, Role.CUSTOMER, "Customer " + id).value())
                .toList();
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
    }

    @Test
    void thousandParallelHoldsForTheSameSlotGiveExactlyOneBooking() throws Exception {
        HttpClient client = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        String body = """
                {"barberId": %d, "serviceId": %d, "start": "%s"}""".formatted(barberId, serviceId, SLOT_START);

        CountDownLatch ready = new CountDownLatch(REQUESTS);   // every thread has built its request
        CountDownLatch go = new CountDownLatch(1);             // the starting gun
        List<Future<Result>> futures = new ArrayList<>();
        long elapsedMillis;

        // Java 21 virtual threads: cheap enough to give every request its own thread.
        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (String token : customerTokens) {
                HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/holds"))
                        .timeout(Duration.ofSeconds(60))
                        .header("Authorization", "Bearer " + token)
                        .header("Idempotency-Key", UUID.randomUUID().toString())
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                futures.add(threads.submit(() -> {
                    ready.countDown();
                    go.await();
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                    return Result.of(response);
                }));
            }
            ready.await();
            long started = System.nanoTime();
            go.countDown();
            List<Result> results = new ArrayList<>();
            for (Future<Result> future : futures) {
                results.add(future.get());
            }
            elapsedMillis = Duration.ofNanos(System.nanoTime() - started).toMillis();

            Map<String, Long> outcomes = results.stream()
                    .collect(Collectors.groupingBy(Result::label, TreeMap::new, Collectors.counting()));
            System.out.printf("%n[ConcurrentHoldTest] %d parallel holds for one slot in %d ms -> %s%n%n",
                    REQUESTS, elapsedMillis, outcomes);

            // ----- what the API said -----
            assertThat(outcomes).containsExactlyInAnyOrderEntriesOf(Map.of(
                    "201", 1L,
                    "409 SLOT_TAKEN", (long) REQUESTS - 1));
        }

        // ----- what the database holds -----
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM bookings WHERE status IN ('HELD', 'CONFIRMED')", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings", Integer.class))
                .as("failed inserts leave no rows at all").isEqualTo(1);
        assertThat(overlappingActivePairs()).as("overlapping active bookings").isZero();

        // ----- and Redis -----
        assertThat(redis.keys(HoldKeys.PREFIX + "*")).hasSize(1);
    }

    /** Independent check straight in SQL: any two active bookings of one barber whose slots overlap. */
    private int overlappingActivePairs() {
        return jdbc.queryForObject("""
                SELECT count(*) FROM bookings a
                JOIN bookings b ON a.barber_id = b.barber_id AND a.id < b.id AND a.slot && b.slot
                WHERE a.status IN ('HELD', 'CONFIRMED') AND b.status IN ('HELD', 'CONFIRMED')
                """, Integer.class);
    }

    /** "201", or "409 SLOT_TAKEN", or anything unexpected such as "500 INTERNAL_ERROR". */
    private record Result(String label) {

        static Result of(HttpResponse<String> response) {
            int status = response.statusCode();
            if (status < 400) {
                return new Result(Integer.toString(status));
            }
            Function<String, String> code = json -> {
                try {
                    return JsonPath.read(json, "$.code");
                } catch (RuntimeException e) {
                    return "?";
                }
            };
            return new Result(status + " " + code.apply(response.body()));
        }
    }
}
