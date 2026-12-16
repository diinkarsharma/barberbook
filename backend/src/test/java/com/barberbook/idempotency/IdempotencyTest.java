package com.barberbook.idempotency;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Idempotency on POST /api/v1/holds. Arjun works Monday 14 Jan 2030 10:00-13:00 IST; Haircut is 30 minutes.
 */
@IntegrationTest
class IdempotencyTest {

    private static final String TEN_AM = "2030-01-14T04:30:00Z";
    private static final String ELEVEN_AM = "2030-01-14T05:30:00Z";

    @Value("${local.server.port}") int port;
    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;
    @Autowired IdempotencyStore store;

    long barberId;
    long serviceId;
    long raviId;
    String ravi;
    String priya;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
        long owner = insertUser("owner", "OWNER");
        long barberUser = insertUser("arjun", "BARBER");
        raviId = insertUser("ravi", "CUSTOMER");
        long priyaId = insertUser("priya", "CUSTOMER");
        ravi = tokens.issue(raviId, Role.CUSTOMER, "Ravi").value();
        priya = tokens.issue(priyaId, Role.CUSTOMER, "Priya").value();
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

    // ----- spec: same key replayed 100 times gives 1 booking -----

    @Test
    void sameKeyReplayedHundredTimesGivesOneBookingAndIdenticalResponses() {
        MvcTestResult first = hold(ravi, "key-100", TEN_AM);
        assertThat(first).hasStatus(HttpStatus.CREATED);
        String firstBody = bodyOf(first);
        String location = first.getResponse().getHeader(HttpHeaders.LOCATION);

        for (int i = 0; i < 99; i++) {
            MvcTestResult retry = hold(ravi, "key-100", TEN_AM);
            assertThat(retry).hasStatus(HttpStatus.CREATED);
            assertThat(bodyOf(retry)).isEqualTo(firstBody);
            assertThat(retry.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo(location);
            assertThat(retry.getResponse().getHeader(IdempotencyFilter.REPLAYED_HEADER)).isEqualTo("true");
        }

        assertThat(count("SELECT count(*) FROM bookings")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM idempotency_keys")).isEqualTo(1);
        assertThat(first.getResponse().getHeader(IdempotencyFilter.REPLAYED_HEADER)).isNull();
    }

    // ----- spec: same key, different body gives 422 -----

    @Test
    void sameKeyWithDifferentBodyIs422() {
        hold(ravi, "key-a", TEN_AM);

        MvcTestResult reused = hold(ravi, "key-a", ELEVEN_AM);

        assertThat(reused).hasStatus(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(reused).bodyJson().extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REUSED");
        assertThat(count("SELECT count(*) FROM bookings")).isEqualTo(1);
    }

    // ----- spec: concurrent requests with the same key give 1 booking -----

    @Test
    void concurrentRequestsWithTheSameKeyGiveOneBooking() throws Exception {
        int parallel = 50;
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/holds"))
                .timeout(Duration.ofSeconds(30))
                .header("Authorization", "Bearer " + ravi)
                .header(IdempotencyFilter.HEADER, "same-key-for-all")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body(TEN_AM)))
                .build();
        CountDownLatch ready = new CountDownLatch(parallel);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < parallel; i++) {
                futures.add(threads.submit(() -> {
                    ready.countDown();
                    go.await();
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                    return label(response);
                }));
            }
            ready.await();
            go.countDown();
            List<String> labels = new ArrayList<>();
            for (Future<String> future : futures) {
                labels.add(future.get());
            }
            Map<String, Long> outcomes = labels.stream()
                    .collect(Collectors.groupingBy(l -> l, TreeMap::new, Collectors.counting()));
            System.out.printf("%n[IdempotencyTest] %d concurrent requests, same key -> %s%n%n", parallel, outcomes);

            // The first finisher gets 201; requests that arrive while it runs get 409 REQUEST_IN_PROGRESS;
            // requests that arrive after it finished get the saved 201 replayed.
            assertThat(outcomes.keySet()).isSubsetOf("201", "201 replayed", "409 REQUEST_IN_PROGRESS");
            assertThat(outcomes.get("201")).isEqualTo(1L);
        }

        assertThat(count("SELECT count(*) FROM bookings")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM idempotency_keys")).isEqualTo(1);
    }

    // ----- more behaviour -----

    @Test
    void errorOutcomesAreReplayedToo() {
        hold(ravi, "ravi-key", TEN_AM);
        MvcTestResult taken = hold(priya, "priya-key", TEN_AM);
        assertThat(taken).hasStatus(HttpStatus.CONFLICT);

        // Even after the slot frees up, the SAME key keeps its first answer: same key, same result.
        jdbc.update("UPDATE bookings SET status = 'CANCELLED'");
        MvcTestResult replay = hold(priya, "priya-key", TEN_AM);
        assertThat(replay).hasStatus(HttpStatus.CONFLICT);
        assertThat(replay).hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(replay).bodyJson().extractingPath("$.code").isEqualTo("SLOT_TAKEN");
        assertThat(replay.getResponse().getHeader(IdempotencyFilter.REPLAYED_HEADER)).isEqualTo("true");

        // A NEW key is a new attempt, and now succeeds.
        assertThat(hold(priya, "priya-key-2", TEN_AM)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void keysArePerUser() {
        assertThat(hold(ravi, "shared-key", TEN_AM)).hasStatus(HttpStatus.CREATED);

        // Priya happens to pick the same key string: it is HER key, not a replay of Ravi's.
        MvcTestResult priyas = hold(priya, "shared-key", ELEVEN_AM);
        assertThat(priyas).hasStatus(HttpStatus.CREATED);
        assertThat(priyas.getResponse().getHeader(IdempotencyFilter.REPLAYED_HEADER)).isNull();
    }

    @Test
    void missingOrOversizedKeyIs400() {
        MvcTestResult missing = mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi)
                .contentType(MediaType.APPLICATION_JSON).content(body(TEN_AM)).exchange();
        assertThat(missing).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(missing).bodyJson().extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REQUIRED");

        assertThat(hold(ravi, "k".repeat(256), TEN_AM)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(count("SELECT count(*) FROM bookings")).isZero();
    }

    @Test
    void keyOlderThanRetentionIsForgotten() {
        jdbc.update("INSERT INTO idempotency_keys (user_id, key, request_hash, response_status, response_body, created_at) "
                + "VALUES (?, 'old-key', 'some-other-request', 201, '{}', now() - interval '25 hours')", raviId);

        assertThat(hold(ravi, "old-key", TEN_AM)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void abandonedInProgressKeyIsReclaimed() {
        // As if the app crashed mid-request two minutes ago, leaving "in progress" behind.
        jdbc.update("INSERT INTO idempotency_keys (user_id, key, request_hash, created_at) "
                + "VALUES (?, 'crashed-key', 'x', now() - interval '2 minutes')", raviId);

        assertThat(hold(ravi, "crashed-key", TEN_AM)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void cleanupDeletesOnlyExpiredKeys() {
        jdbc.update("INSERT INTO idempotency_keys (user_id, key, request_hash, created_at) "
                + "VALUES (?, 'old', 'x', now() - interval '25 hours'), (?, 'new', 'x', now())", raviId, raviId);

        assertThat(store.deleteExpired(java.time.Instant.now())).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT key FROM idempotency_keys", String.class)).containsExactly("new");
    }

    @Test
    void otherEndpointsAreNotAffected() {
        assertThat(mvc.get().uri("/api/v1/shops").header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi))
                .hasStatusOk();
        assertThat(count("SELECT count(*) FROM idempotency_keys")).isZero();
    }

    // ----- helpers -----

    private MvcTestResult hold(String token, String key, String start) {
        return mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyFilter.HEADER, key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(start))
                .exchange();
    }

    private String body(String start) {
        return """
                {"barberId": %d, "serviceId": %d, "start": "%s"}""".formatted(barberId, serviceId, start);
    }

    private static String bodyOf(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private static String label(HttpResponse<String> response) {
        boolean replayed = response.headers().firstValue(IdempotencyFilter.REPLAYED_HEADER).isPresent();
        if (response.statusCode() < 400) {
            return response.statusCode() + (replayed ? " replayed" : "");
        }
        String code;
        try {
            code = JsonPath.read(response.body(), "$.code");
        } catch (RuntimeException e) {
            code = "?";
        }
        return response.statusCode() + " " + code;
    }

    private long insertUser(String handle, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", handle, role);
    }

    private int count(String sql) {
        return jdbc.queryForObject(sql, Integer.class);
    }
}
