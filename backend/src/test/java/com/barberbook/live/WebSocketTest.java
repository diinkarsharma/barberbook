package com.barberbook.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.hold.HoldSweeper;
import com.barberbook.idempotency.IdempotencyFilter;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * A real STOMP client over a real WebSocket to the running app, like a browser.
 */
@IntegrationTest
class WebSocketTest {

    @Value("${local.server.port}") int port;
    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;
    @Autowired HoldSweeper sweeper;

    WebSocketStompClient client;
    long barberId;
    long serviceId;
    String ravi;
    String priya;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
        client = StompRecorder.newClient();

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
        client.stop();
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
    }

    // ----- authentication on CONNECT -----

    @Test
    void connectWithoutTokenIsRefused() throws Exception {
        assertThat(connectExpectingError(new StompHeaders())).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void connectWithForgedTokenIsRefused() throws Exception {
        assertThat(connectExpectingError(StompRecorder.bearer("not-a-real-jwt"))).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void handshakeFromAForeignWebsiteIsRefused() {
        WebSocketHttpHeaders handshake = new WebSocketHttpHeaders();
        handshake.setOrigin("https://evil.example");

        assertThatThrownBy(() -> client.connectAsync(url(), handshake, StompRecorder.bearer(ravi), new StompRecorder())
                .get(5, TimeUnit.SECONDS))
                .hasRootCauseMessage("The HTTP response from the server [403] did not permit the HTTP upgrade to WebSocket");
    }

    // ----- authorization on SUBSCRIBE and SEND -----

    @Test
    void subscribingOutsideTheAllowListIsRefused() throws Exception {
        StompRecorder recorder = new StompRecorder();
        StompSession session = client.connectAsync(url(), new WebSocketHttpHeaders(), StompRecorder.bearer(ravi), recorder)
                .get(5, TimeUnit.SECONDS);

        // The internal per-session queue Spring uses behind /user/queue/bookings: never directly subscribable.
        session.subscribe("/queue/bookings", recorder);

        assertThat(recorder.errors.poll(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    @Test
    void sendingMessagesIsRefused() throws Exception {
        StompRecorder recorder = new StompRecorder();
        StompSession session = client.connectAsync(url(), new WebSocketHttpHeaders(), StompRecorder.bearer(ravi), recorder)
                .get(5, TimeUnit.SECONDS);

        session.send("/app/anything", Map.of("hello", "world"));

        assertThat(recorder.errors.poll(5, TimeUnit.SECONDS)).isEqualTo("FORBIDDEN");
    }

    // ----- a real push -----

    @Test
    void customerIsToldLiveWhenTheirHoldExpiresAndNobodyElseHearsIt() throws Exception {
        StompRecorder raviInbox = new StompRecorder();
        StompRecorder priyaInbox = new StompRecorder();
        StompSession raviSession = client.connectAsync(url(), new WebSocketHttpHeaders(), StompRecorder.bearer(ravi), raviInbox)
                .get(5, TimeUnit.SECONDS);
        StompSession priyaSession = client.connectAsync(url(), new WebSocketHttpHeaders(), StompRecorder.bearer(priya), priyaInbox)
                .get(5, TimeUnit.SECONDS);
        raviSession.subscribe("/user/queue/bookings", raviInbox);
        priyaSession.subscribe("/user/queue/bookings", priyaInbox);
        Thread.sleep(300);                                       // let both SUBSCRIBE frames reach the broker

        long bookingId = holdAsRavi();
        jdbc.update("UPDATE bookings SET hold_expires_at = now() - interval '1 second' WHERE id = ?", bookingId);
        sweeper.sweep();

        Map<String, Object> pushed = raviInbox.messages.poll(5, TimeUnit.SECONDS);
        assertThat(pushed).containsEntry("bookingId", (int) bookingId).containsEntry("status", "EXPIRED");
        assertThat(priyaInbox.messages.poll(1, TimeUnit.SECONDS)).as("Priya must not get Ravi's update").isNull();
        assertThat(raviInbox.errors).isEmpty();
    }

    // ----- helpers -----

    private String url() {
        return "ws://127.0.0.1:" + port + "/ws";
    }


    /** Connects and returns the ERROR frame's message, or fails the test if no error arrives. */
    private String connectExpectingError(StompHeaders connectHeaders) throws Exception {
        StompRecorder recorder = new StompRecorder();
        client.connectAsync(url(), new WebSocketHttpHeaders(), connectHeaders, recorder);
        String error = recorder.errors.poll(5, TimeUnit.SECONDS);
        assertThat(error).as("expected an ERROR frame").isNotNull();
        assertThat(recorder.connected).as("must not be connected").isFalse();
        return error;
    }

    private long holdAsRavi() {
        var result = mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi)
                .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"barberId": %d, "serviceId": %d, "start": "2030-01-14T04:30:00Z"}"""
                        .formatted(barberId, serviceId))
                .exchange();
        String json = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(json, "$.bookingId")).longValue();
    }

    private long user(String handle, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", handle, role);
    }
}
