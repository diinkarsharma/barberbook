package com.barberbook.waitlist;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.hold.HoldKeys;
import com.barberbook.hold.HoldSweeper;
import com.barberbook.idempotency.IdempotencyFilter;
import com.barberbook.live.StompRecorder;
import com.barberbook.security.TokenService;
import com.barberbook.user.Role;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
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
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/**
 * Fade Factory: barbers Arjun and Bala, both Monday 14 Jan 2030 10:00-13:00 IST.
 * Services: Haircut (30 min), Hair Colour (60 min).
 * Ravi books Arjun 10:00-10:30, then cancels. The waitlist, in joining order:
 *   1. Uma   - Arjun, Hair Colour (60 min)  -> too long for a 30-minute gap, must be skipped
 *   2. Priya - Arjun, Haircut               -> first real match
 *   3. Sam   - any barber, Haircut          -> second match
 *   4. Tara  - Bala, Haircut                -> wrong barber, never offered Arjun's slot
 */
@IntegrationTest
@RecordApplicationEvents
class WaitlistTest {

    private static final String DATE = "2030-01-14";
    private static final String TEN_AM = "2030-01-14T04:30:00Z";

    @Value("${local.server.port}") int port;
    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;
    @Autowired HoldSweeper sweeper;
    @Autowired ApplicationEvents events;

    long arjun;
    long bala;
    long haircut;
    long colour;
    long otherShopBarber;
    Map<String, Long> ids = new java.util.HashMap<>();
    Map<String, String> token = new java.util.HashMap<>();

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
        long meera = user("meera", "OWNER");
        long kiran = user("kiran", "OWNER");
        long fade = shop(meera, "Fade Factory");
        long kings = shop(kiran, "Kings Cuts");
        arjun = barber(fade, user("arjun", "BARBER"), "Arjun");
        bala = barber(fade, user("bala", "BARBER"), "Bala");
        otherShopBarber = barber(kings, user("chetan", "BARBER"), "Chetan");
        haircut = service(fade, "Haircut", 30);
        colour = service(fade, "Hair Colour", 60);
        for (long b : new long[] {arjun, bala}) {
            jdbc.update("INSERT INTO barber_shifts (barber_id, day_of_week, start_time, end_time) "
                    + "VALUES (?, 1, '10:00', '13:00')", b);
        }
        for (String name : new String[] {"ravi", "uma", "priya", "sam", "tara"}) {
            long id = user(name, "CUSTOMER");
            ids.put(name, id);
            token.put(name, tokens.issue(id, Role.CUSTOMER, name).value());
        }
        token.put("arjun", tokens.issue(jdbc.queryForObject(
                "SELECT id FROM users WHERE email = 'arjun@test.local'", Long.class), Role.BARBER, "Arjun").value());
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
    }

    // ----- joining and leaving -----

    @Test
    void joinCreatesWaitingEntryAndDuplicatesAreRefused() {
        MvcTestResult joined = join("priya", arjun, haircut, DATE);
        assertThat(joined).hasStatus(HttpStatus.CREATED);
        assertThat(joined).bodyJson().extractingPath("$.status").isEqualTo("WAITING");
        assertThat(joined).bodyJson().extractingPath("$.serviceName").isEqualTo("Haircut");
        assertThat(joined).bodyJson().extractingPath("$.barberName").isEqualTo("Arjun");
        assertThat(joined).bodyJson().extractingPath("$.shopName").isEqualTo("Fade Factory");
        assertThat(joined.getResponse().getHeader(HttpHeaders.LOCATION)).startsWith("/api/v1/waitlist/");

        MvcTestResult again = join("priya", arjun, haircut, DATE);
        assertThat(again).hasStatus(HttpStatus.CONFLICT);
        assertThat(again).bodyJson().extractingPath("$.code").isEqualTo("ALREADY_ON_WAITLIST");

        // "Any barber" twice is also a duplicate: the unique index uses NULLS NOT DISTINCT.
        assertThat(join("priya", null, haircut, DATE)).hasStatus(HttpStatus.CREATED);
        assertThat(join("priya", null, haircut, DATE)).hasStatus(HttpStatus.CONFLICT);
    }

    @Test
    void joinValidation() {
        assertThat(join("priya", arjun, haircut, "2020-01-13")).hasStatus(HttpStatus.BAD_REQUEST);     // past
        assertThat(join("priya", otherShopBarber, haircut, DATE)).hasStatus(HttpStatus.NOT_FOUND);    // wrong shop
        assertThat(join("priya", arjun, 999_999L, DATE)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(mvc.post().uri("/api/v1/waitlist")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get("arjun"))
                .contentType(MediaType.APPLICATION_JSON)
                .content(joinBody(arjun, haircut, DATE)))
                .hasStatus(HttpStatus.FORBIDDEN);                                                       // barbers can't join
    }

    @Test
    void leaveOwnEntryOnlyOnce() {
        long entry = entryId(join("priya", arjun, haircut, DATE));

        assertThat(leave("sam", entry)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(leave("priya", entry)).hasStatusOk().bodyJson().extractingPath("$.status").isEqualTo("CANCELLED");
        assertThat(leave("priya", entry)).hasStatus(HttpStatus.CONFLICT);
        assertThat(mvc.get().uri("/api/v1/waitlist/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get("priya")))
                .bodyJson().extractingPath("$[0].status").isEqualTo("CANCELLED");
    }

    // ----- spec: a cancel offers the slot to the right customer -----

    @Test
    void cancelOffersTheSlotToTheOldestMatchingCustomerAndTellsThemLive() throws Exception {
        long raviBooking = bookAndConfirm("ravi", TEN_AM);
        joinTheQueue();

        WebSocketStompClient client = StompRecorder.newClient();
        StompRecorder priyaInbox = new StompRecorder();
        StompSession session = client.connectAsync("ws://127.0.0.1:" + port + "/ws", new WebSocketHttpHeaders(),
                StompRecorder.bearer(token.get("priya")), priyaInbox).get(5, TimeUnit.SECONDS);
        session.subscribe("/user/queue/waitlist", priyaInbox);
        Thread.sleep(300);

        Instant before = Instant.now();
        assertThat(cancel("ravi", raviBooking)).hasStatusOk();

        assertThat(entryStatus("uma")).as("60 min doesn't fit 30 min").isEqualTo("WAITING");
        assertThat(entryStatus("priya")).isEqualTo("OFFERED");
        assertThat(entryStatus("sam")).isEqualTo("WAITING");
        assertThat(entryStatus("tara")).isEqualTo("WAITING");

        long offered = offeredBooking("priya");
        Map<String, Object> hold = jdbc.queryForMap(
                "SELECT customer_id, status, start_at, hold_expires_at FROM bookings WHERE id = ?", offered);
        assertThat(hold.get("customer_id")).isEqualTo(ids.get("priya"));
        assertThat(hold.get("status")).isEqualTo("HELD");
        assertThat(((Timestamp) hold.get("start_at")).toInstant()).isEqualTo(Instant.parse(TEN_AM));
        assertThat(Duration.between(before, ((Timestamp) hold.get("hold_expires_at")).toInstant()))
                .as("waitlist offers last 10 minutes")
                .isBetween(Duration.ofMinutes(10).minusSeconds(5), Duration.ofMinutes(10).plusSeconds(5));
        assertThat(redis.hasKey(HoldKeys.forBooking(offered))).isTrue();

        Map<String, Object> pushed = priyaInbox.messages.poll(5, TimeUnit.SECONDS);
        assertThat(pushed).as("live offer").isNotNull()
                .containsEntry("bookingId", (int) offered)
                .containsEntry("start", TEN_AM);
        assertThat(events.stream(WaitlistOffer.class)).hasSize(1);
        client.stop();
    }

    // ----- spec: an expired offer moves to the next entry -----

    @Test
    void expiredOfferMovesToTheNextEntryAndStopsWhenNobodyMatches() {
        long raviBooking = bookAndConfirm("ravi", TEN_AM);
        joinTheQueue();
        cancel("ravi", raviBooking);
        long priyaOffer = offeredBooking("priya");

        expireNow(priyaOffer);

        assertThat(entryStatus("priya")).as("missed her offer").isEqualTo("CANCELLED");
        assertThat(entryStatus("sam")).as("next in line, any barber").isEqualTo("OFFERED");
        long samOffer = offeredBooking("sam");
        assertThat(jdbc.queryForObject("SELECT customer_id FROM bookings WHERE id = ?", Long.class, samOffer))
                .isEqualTo(ids.get("sam"));

        expireNow(samOffer);

        assertThat(entryStatus("sam")).isEqualTo("CANCELLED");
        assertThat(entryStatus("tara")).as("wants Bala, not Arjun").isEqualTo("WAITING");
        assertThat(entryStatus("uma")).as("service too long").isEqualTo("WAITING");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bookings WHERE status IN ('HELD', 'CONFIRMED')",
                Integer.class)).as("slot is simply free now").isZero();
    }

    @Test
    void confirmingAnOfferMarksTheEntryBooked() {
        long raviBooking = bookAndConfirm("ravi", TEN_AM);
        joinTheQueue();
        cancel("ravi", raviBooking);
        long offered = offeredBooking("priya");

        assertThat(confirm("priya", offered)).hasStatusOk();

        assertThat(entryStatus("priya")).isEqualTo("BOOKED");
        assertThat(entryStatus("sam")).isEqualTo("WAITING");
    }

    @Test
    void leavingWithAPendingOfferIsRefused() {
        long raviBooking = bookAndConfirm("ravi", TEN_AM);
        long entry = entryId(join("priya", arjun, haircut, DATE));
        cancel("ravi", raviBooking);

        MvcTestResult result = leave("priya", entry);

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("WAITLIST_OFFER_PENDING");
    }

    @Test
    void aLongerFreedSlotGoesToTheLongerService() {
        long raviColour = bookAndConfirm("ravi", TEN_AM, colour);   // 60 minutes, 10:00-11:00
        joinTheQueue();

        cancel("ravi", raviColour);

        assertThat(entryStatus("uma")).as("joined first, and 60 min now fits").isEqualTo("OFFERED");
        assertThat(entryStatus("priya")).isEqualTo("WAITING");
    }

    // ----- helpers -----

    private void joinTheQueue() {
        join("uma", arjun, colour, DATE);
        join("priya", arjun, haircut, DATE);
        join("sam", null, haircut, DATE);
        join("tara", bala, haircut, DATE);
    }

    private void expireNow(long bookingId) {
        jdbc.update("UPDATE bookings SET hold_expires_at = now() - interval '1 second' WHERE id = ?", bookingId);
        sweeper.sweep();
    }

    private long bookAndConfirm(String who, String start) {
        return bookAndConfirm(who, start, haircut);
    }

    private long bookAndConfirm(String who, String start, long serviceId) {
        MvcTestResult held = mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who))
                .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"barberId": %d, "serviceId": %d, "start": "%s"}""".formatted(arjun, serviceId, start))
                .exchange();
        assertThat(held).hasStatus(HttpStatus.CREATED);
        long id = ((Number) JsonPath.read(body(held), "$.bookingId")).longValue();
        assertThat(confirm(who, id)).hasStatusOk();
        return id;
    }

    private MvcTestResult confirm(String who, long bookingId) {
        return mvc.post().uri("/api/v1/bookings/" + bookingId + "/confirm")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who))
                .header(IdempotencyFilter.HEADER, UUID.randomUUID().toString())
                .exchange();
    }

    private MvcTestResult cancel(String who, long bookingId) {
        return mvc.post().uri("/api/v1/bookings/" + bookingId + "/cancel")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who)).exchange();
    }

    private MvcTestResult join(String who, Long barberId, long serviceId, String date) {
        return mvc.post().uri("/api/v1/waitlist")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who))
                .contentType(MediaType.APPLICATION_JSON)
                .content(joinBody(barberId, serviceId, date))
                .exchange();
    }

    private static String joinBody(Long barberId, long serviceId, String date) {
        return """
                {"barberId": %s, "serviceId": %d, "date": "%s"}""".formatted(barberId, serviceId, date);
    }

    private MvcTestResult leave(String who, long entryId) {
        return mvc.delete().uri("/api/v1/waitlist/" + entryId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token.get(who)).exchange();
    }

    private String entryStatus(String who) {
        return jdbc.queryForObject("SELECT status FROM waitlist_entries WHERE customer_id = ? ORDER BY id DESC LIMIT 1",
                String.class, ids.get(who));
    }

    private long offeredBooking(String who) {
        return jdbc.queryForObject("SELECT offered_booking_id FROM waitlist_entries WHERE customer_id = ? "
                + "AND offered_booking_id IS NOT NULL ORDER BY id DESC LIMIT 1", Long.class, ids.get(who));
    }

    private static long entryId(MvcTestResult result) {
        return ((Number) JsonPath.read(body(result), "$.id")).longValue();
    }

    private static String body(MvcTestResult result) {
        return new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
    }

    private long user(String handle, String role) {
        return jdbc.queryForObject("INSERT INTO users (email, password_hash, name, role) VALUES (?, 'x', ?, ?) "
                + "RETURNING id", Long.class, handle + "@test.local", handle, role);
    }

    private long shop(long owner, String name) {
        return jdbc.queryForObject("INSERT INTO shops (owner_id, name) VALUES (?, ?) RETURNING id", Long.class, owner, name);
    }

    private long barber(long shop, long user, String name) {
        return jdbc.queryForObject("INSERT INTO barbers (shop_id, user_id, display_name) VALUES (?, ?, ?) RETURNING id",
                Long.class, shop, user, name);
    }

    private long service(long shop, String name, int minutes) {
        return jdbc.queryForObject("INSERT INTO services (shop_id, name, duration_minutes, price_display) "
                + "VALUES (?, ?, ?, 'Rs 100') RETURNING id", Long.class, shop, name, minutes);
    }
}
