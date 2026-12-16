package com.barberbook.booking;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.hold.HoldKeys;
import com.barberbook.idempotency.IdempotencyFilter;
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
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Confirm, cancel, my bookings and the barber's day view.
 * Fade Factory (owner Meera): barbers Arjun and Bala. Kings Cuts (owner Kiran). Customers Ravi and Priya.
 * Arjun works Monday 14 Jan 2030 10:00-13:00 IST; Haircut is 30 minutes.
 */
@IntegrationTest
class BookingApiTest {

    private static final String TEN_AM = "2030-01-14T04:30:00Z";
    private static final String ELEVEN_AM = "2030-01-14T05:30:00Z";

    @Value("${local.server.port}") int port;
    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;

    long arjun;
    long bala;
    long haircut;
    String ravi;
    String priya;
    String arjunToken;
    String balaToken;
    String meera;
    String kiran;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
        long meeraId = user("meera", "OWNER", "Meera");
        long kiranId = user("kiran", "OWNER", "Kiran");
        long arjunUser = user("arjun", "BARBER", "Arjun");
        long balaUser = user("bala", "BARBER", "Bala");
        long raviId = user("ravi", "CUSTOMER", "Ravi Kumar");
        long priyaId = user("priya", "CUSTOMER", "Priya Shah");
        long fade = jdbc.queryForObject("INSERT INTO shops (owner_id, name) VALUES (?, 'Fade Factory') RETURNING id",
                Long.class, meeraId);
        jdbc.update("INSERT INTO shops (owner_id, name) VALUES (?, 'Kings Cuts')", kiranId);
        arjun = barber(fade, arjunUser, "Arjun");
        bala = barber(fade, balaUser, "Bala");
        haircut = jdbc.queryForObject("INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                + "VALUES (?, 'Haircut', 30, 'Rs 300') RETURNING id", Long.class, fade);
        jdbc.update("INSERT INTO barber_shifts (barber_id, day_of_week, start_time, end_time) VALUES (?, 1, '10:00', '13:00')",
                arjun);

        ravi = tokens.issue(raviId, Role.CUSTOMER, "Ravi").value();
        priya = tokens.issue(priyaId, Role.CUSTOMER, "Priya").value();
        arjunToken = tokens.issue(arjunUser, Role.BARBER, "Arjun").value();
        balaToken = tokens.issue(balaUser, Role.BARBER, "Bala").value();
        meera = tokens.issue(meeraId, Role.OWNER, "Meera").value();
        kiran = tokens.issue(kiranId, Role.OWNER, "Kiran").value();
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
    }

    // ----- confirm -----

    @Test
    void confirmTurnsHoldIntoBookingAndRemovesTheRedisTimer() {
        long id = hold(ravi, TEN_AM);
        assertThat(redis.hasKey(HoldKeys.forBooking(id))).isTrue();

        MvcTestResult result = confirm(ravi, id, UUID.randomUUID().toString());

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("CONFIRMED");
        assertThat(result).bodyJson().extractingPath("$.barberName").isEqualTo("Arjun");
        assertThat(result).bodyJson().extractingPath("$.serviceName").isEqualTo("Haircut");
        assertThat(result).bodyJson().extractingPath("$.holdExpiresAt").isNull();
        assertThat(status(id)).isEqualTo("CONFIRMED");
        assertThat(redis.hasKey(HoldKeys.forBooking(id))).isFalse();
    }

    @Test
    void expiredHoldCannotBeConfirmed() {
        long id = hold(ravi, TEN_AM);
        // The hold ran out a second ago; neither Redis nor the sweeper has marked it yet.
        jdbc.update("UPDATE bookings SET hold_expires_at = now() - interval '1 second' WHERE id = ?", id);

        MvcTestResult result = confirm(ravi, id, UUID.randomUUID().toString());

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("HOLD_EXPIRED");
        assertThat(status(id)).isEqualTo("HELD");
    }

    @Test
    void alreadyExpiredOrConfirmedBookingIs409StateConflict() {
        long id = hold(ravi, TEN_AM);
        jdbc.update("UPDATE bookings SET status = 'EXPIRED' WHERE id = ?", id);

        MvcTestResult result = confirm(ravi, id, UUID.randomUUID().toString());

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("BOOKING_STATE_CONFLICT");
    }

    @Test
    void confirmNeedsAnIdempotencyKeyAndReplaysWithIt() {
        long id = hold(ravi, TEN_AM);

        MvcTestResult noKey = mvc.post().uri("/api/v1/bookings/" + id + "/confirm")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi).exchange();
        assertThat(noKey).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(noKey).bodyJson().extractingPath("$.code").isEqualTo("IDEMPOTENCY_KEY_REQUIRED");

        String key = UUID.randomUUID().toString();
        assertThat(confirm(ravi, id, key)).hasStatusOk();
        MvcTestResult retry = confirm(ravi, id, key);
        assertThat(retry).hasStatusOk();                                  // not 409 "already confirmed"
        assertThat(retry.getResponse().getHeader(IdempotencyFilter.REPLAYED_HEADER)).isEqualTo("true");
    }

    @Test
    void cannotConfirmSomeoneElsesHold() {
        long id = hold(ravi, TEN_AM);

        assertThat(confirm(priya, id, UUID.randomUUID().toString())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(confirm(arjunToken, id, UUID.randomUUID().toString())).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(status(id)).isEqualTo("HELD");
    }

    @Test
    void twoConfirmsAtOnceOnlyOneWins() throws Exception {
        long id = hold(ravi, TEN_AM);
        int parallel = 10;
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build();
        CountDownLatch ready = new CountDownLatch(parallel);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        try (ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < parallel; i++) {
                // Different keys on purpose: these are separate taps, so idempotency doesn't merge them.
                HttpRequest request = HttpRequest.newBuilder(
                                URI.create("http://127.0.0.1:" + port + "/api/v1/bookings/" + id + "/confirm"))
                        .header("Authorization", "Bearer " + ravi)
                        .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                        .POST(HttpRequest.BodyPublishers.noBody())
                        .build();
                futures.add(threads.submit(() -> {
                    ready.countDown();
                    go.await();
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                    return response.statusCode() == 200 ? "200"
                            : response.statusCode() + " " + JsonPath.read(response.body(), "$.code");
                }));
            }
            ready.await();
            go.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> future : futures) {
                outcomes.add(future.get());
            }
            System.out.printf("%n[BookingApiTest] %d simultaneous confirms -> %s%n%n", parallel,
                    outcomes.stream().sorted().toList());

            // Losers either read the row after the winner committed (BOOKING_STATE_CONFLICT) or read it
            // before and lost the @Version check on UPDATE (CONCURRENT_UPDATE).
            assertThat(outcomes).filteredOn("200"::equals).hasSize(1);
            assertThat(outcomes).allMatch(o -> o.equals("200")
                    || o.equals("409 BOOKING_STATE_CONFLICT") || o.equals("409 CONCURRENT_UPDATE"));
        }
        assertThat(status(id)).isEqualTo("CONFIRMED");
        assertThat(jdbc.queryForObject("SELECT version FROM bookings WHERE id = ?", Long.class, id)).isEqualTo(1);
    }

    // ----- cancel -----

    @Test
    void cancelFreesTheSlotForSomeoneElse() {
        long id = hold(ravi, TEN_AM);
        confirm(ravi, id, UUID.randomUUID().toString());

        MvcTestResult result = cancel(ravi, id);

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");
        assertThat(holdResult(priya, TEN_AM)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void onlyConfirmedBookingsCanBeCancelledAndOnlyByTheirCustomer() {
        long id = hold(ravi, TEN_AM);

        assertThat(cancel(ravi, id)).hasStatus(HttpStatus.CONFLICT);          // still HELD
        confirm(ravi, id, UUID.randomUUID().toString());
        assertThat(cancel(priya, id)).hasStatus(HttpStatus.NOT_FOUND);        // not hers
        assertThat(cancel(ravi, id)).hasStatusOk();
        assertThat(cancel(ravi, id)).hasStatus(HttpStatus.CONFLICT);          // already cancelled
    }

    // ----- my bookings -----

    @Test
    void myBookingsListsOnlyMineNewestFirstWithNames() {
        long first = hold(ravi, TEN_AM);
        long second = hold(ravi, ELEVEN_AM);
        hold(priya, "2030-01-14T06:30:00Z");

        MvcTestResult result = mvc.get().uri("/api/v1/bookings/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi).exchange();

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$[*].id").asArray()
                .containsExactly((int) second, (int) first);
        assertThat(result).bodyJson().extractingPath("$[0].shopName").isEqualTo("Fade Factory");
        assertThat(result).bodyJson().extractingPath("$[0].timezone").isEqualTo("Asia/Kolkata");
        assertThat(result).bodyJson().extractingPath("$[0].holdExpiresAt").isNotNull();
    }

    // ----- barber's day view -----

    @Test
    void barberSeesTheirDayWithCustomerNames() {
        long held = hold(ravi, TEN_AM);
        long confirmed = hold(priya, ELEVEN_AM);
        confirm(priya, confirmed, UUID.randomUUID().toString());
        long cancelled = hold(ravi, "2030-01-14T06:30:00Z");
        confirm(ravi, cancelled, UUID.randomUUID().toString());
        cancel(ravi, cancelled);

        MvcTestResult result = dayView(arjunToken, arjun, "2030-01-14");

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.barberName").isEqualTo("Arjun");
        assertThat(result).bodyJson().extractingPath("$.bookings[*].id").asArray()
                .containsExactly((int) held, (int) confirmed);                // cancelled one is not shown
        assertThat(result).bodyJson().extractingPath("$.bookings[*].customerName").asArray()
                .containsExactly("Ravi Kumar", "Priya Shah");
        assertThat(dayView(arjunToken, arjun, "2030-01-15")).bodyJson()
                .extractingPath("$.bookings").asArray().isEmpty();
    }

    @Test
    void dayViewIsOnlyForThatBarberOrTheShopOwner() {
        assertThat(dayView(meera, arjun, "2030-01-14")).hasStatusOk();
        assertThat(dayView(balaToken, arjun, "2030-01-14")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(dayView(kiran, arjun, "2030-01-14")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(dayView(ravi, arjun, "2030-01-14")).hasStatus(HttpStatus.FORBIDDEN);
    }

    // ----- helpers -----

    private long hold(String token, String start) {
        MvcTestResult result = holdResult(token, start);
        assertThat(result).hasStatus(HttpStatus.CREATED);
        String json = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(json, "$.bookingId")).longValue();
    }

    private MvcTestResult holdResult(String token, String start) {
        return mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"barberId": %d, "serviceId": %d, "start": "%s"}""".formatted(arjun, haircut, start))
                .exchange();
    }

    private MvcTestResult confirm(String token, long id, String key) {
        return mvc.post().uri("/api/v1/bookings/" + id + "/confirm")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(IdempotencyFilter.HEADER, key)
                .exchange();
    }

    private MvcTestResult cancel(String token, long id) {
        return mvc.post().uri("/api/v1/bookings/" + id + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private MvcTestResult dayView(String token, long barberId, String date) {
        return mvc.get().uri("/api/v1/barbers/" + barberId + "/bookings?date=" + date)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    private String status(long id) {
        return jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, id);
    }

    private long user(String handle, String role, String name) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", name, role);
    }

    private long barber(long shop, long user, String name) {
        return jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) VALUES (?, ?, ?) RETURNING id",
                Long.class, shop, user, name);
    }
}
