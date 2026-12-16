package com.barberbook.hold;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.RedisCleaner;
import com.barberbook.schedule.BarberBreak;
import com.barberbook.schedule.BarberBreakRepository;
import com.barberbook.schedule.BarberShift;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.security.TokenService;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * POST /api/v1/holds end to end: real Postgres (constraint), real Redis (timer).
 * Arjun works Monday 14 Jan 2030, 10:00-13:00 IST, break 11:00-11:15. Haircut = 30 minutes.
 */
@IntegrationTest
class HoldApiTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final LocalDate MONDAY = LocalDate.of(2030, 1, 14);

    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired StringRedisTemplate redis;
    @Autowired TokenService tokens;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BarberShiftRepository shifts;
    @Autowired BarberBreakRepository breaks;

    long arjun;
    long haircut;
    long otherShopService;
    long raviId;
    String ravi;
    String priya;
    String arjunToken;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);

        long owner = user("owner", Role.OWNER);
        raviId = user("ravi", Role.CUSTOMER);
        long priyaId = user("priya", Role.CUSTOMER);
        long arjunUser = user("arjun", Role.BARBER);
        ravi = tokens.issue(raviId, Role.CUSTOMER, "Ravi").value();
        priya = tokens.issue(priyaId, Role.CUSTOMER, "Priya").value();
        arjunToken = tokens.issue(arjunUser, Role.BARBER, "Arjun").value();

        long shop = shops.save(Shop.create(owner, "Fade Factory", KOLKATA)).getId();
        long otherShop = shops.save(Shop.create(owner, "Kings Cuts", KOLKATA)).getId();
        arjun = barbers.save(Barber.create(shop, arjunUser, "Arjun")).getId();
        haircut = services.save(ServiceOffering.create(shop, "Haircut", 30, "Rs 300")).getId();
        otherShopService = services.save(ServiceOffering.create(otherShop, "Shave", 20, "Rs 120")).getId();
        shifts.save(BarberShift.create(arjun, DayOfWeek.MONDAY, LocalTime.of(10, 0), LocalTime.of(13, 0)));
        breaks.save(BarberBreak.create(arjun, DayOfWeek.MONDAY, LocalTime.of(11, 0), LocalTime.of(11, 15)));
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
        RedisCleaner.flush(redis);
    }

    // ----- the happy path -----

    @Test
    void holdCreatesHeldBookingWithFiveMinuteExpiryAndRedisTimer() {
        Instant before = Instant.now();
        MvcTestResult result = hold(ravi, haircut, "10:00");

        assertThat(result).hasStatus(HttpStatus.CREATED);
        assertThat(result).bodyJson().extractingPath("$.status").isEqualTo("HELD");
        assertThat(result).bodyJson().extractingPath("$.start").isEqualTo("2030-01-14T04:30:00Z");
        assertThat(result).bodyJson().extractingPath("$.end").isEqualTo("2030-01-14T05:00:00Z");
        long id = bookingId(result);
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION)).isEqualTo("/api/v1/bookings/" + id);

        Timestamp expiresAt = jdbc.queryForObject(
                "SELECT hold_expires_at FROM bookings WHERE id = ? AND status = 'HELD'", Timestamp.class, id);
        assertThat(Duration.between(before, expiresAt.toInstant()))
                .isBetween(Duration.ofMinutes(5).minusSeconds(5), Duration.ofMinutes(5).plusSeconds(5));

        assertThat(redis.opsForValue().get(HoldKeys.forBooking(id))).isEqualTo(Long.toString(id));
        Long ttlSeconds = redis.getExpire(HoldKeys.forBooking(id), TimeUnit.SECONDS);
        assertThat(ttlSeconds).isBetween(290L, 300L);
    }

    // ----- the no-double-booking guarantee -----

    @Test
    void sameSlotForSecondCustomerIs409SlotTaken() {
        hold(ravi, haircut, "10:00");

        MvcTestResult second = hold(priya, haircut, "10:00");

        assertThat(second).hasStatus(HttpStatus.CONFLICT);
        assertThat(second).bodyJson().extractingPath("$.code").isEqualTo("SLOT_TAKEN");
        assertThat(activeBookings()).isEqualTo(1);
    }

    @Test
    void overlappingStartIs409ButTouchingStartWorks() {
        hold(ravi, haircut, "10:00");                                    // 10:00-10:30

        assertThat(hold(priya, haircut, "10:15")).hasStatus(HttpStatus.CONFLICT);   // 10:15-10:45 overlaps
        assertThat(hold(priya, haircut, "10:30")).hasStatus(HttpStatus.CREATED);    // 10:30-11:00 touches
    }

    @Test
    void failedHoldLeavesNoRedisTimerBehind() {
        hold(ravi, haircut, "10:00");
        hold(priya, haircut, "10:00");                                   // rolled back by the constraint

        assertThat(redis.keys(HoldKeys.PREFIX + "*")).hasSize(1);
    }

    // ----- schedule checks (Java) -----

    @Test
    void timesOutsideTheScheduleAre409SlotUnavailable() {
        for (String time : new String[] {"09:00", "11:00", "12:45", "10:07"}) {    // before shift, break, overruns end, off-grid
            MvcTestResult result = hold(ravi, haircut, time);
            assertThat(result).as(time).hasStatus(HttpStatus.CONFLICT);
            assertThat(result).as(time).bodyJson().extractingPath("$.code").isEqualTo("SLOT_UNAVAILABLE");
        }
        assertThat(activeBookings()).isZero();
    }

    @Test
    void pastStartIs409SlotUnavailable() {
        MvcTestResult result = holdAt(ravi, haircut, Instant.parse("2020-01-13T04:30:00Z"));   // a past Monday 10:00 IST

        assertThat(result).hasStatus(HttpStatus.CONFLICT);
        assertThat(result).bodyJson().extractingPath("$.code").isEqualTo("SLOT_UNAVAILABLE");
    }

    @Test
    void serviceFromAnotherShopIs404() {
        assertThat(hold(ravi, otherShopService, "10:00")).hasStatus(HttpStatus.NOT_FOUND);
    }

    // ----- hold cap -----

    @Test
    void thirdActiveHoldIs409HoldLimitReached() {
        assertThat(hold(ravi, haircut, "10:00")).hasStatus(HttpStatus.CREATED);
        assertThat(hold(ravi, haircut, "10:30")).hasStatus(HttpStatus.CREATED);

        MvcTestResult third = hold(ravi, haircut, "12:00");

        assertThat(third).hasStatus(HttpStatus.CONFLICT);
        assertThat(third).bodyJson().extractingPath("$.code").isEqualTo("HOLD_LIMIT_REACHED");
    }

    @Test
    void expiredHoldsDoNotCountTowardsTheCap() {
        hold(ravi, haircut, "10:00");
        hold(ravi, haircut, "10:30");
        // Pretend both holds ran out a minute ago and the sweeper hasn't run yet.
        jdbc.update("UPDATE bookings SET hold_expires_at = now() - interval '1 minute' WHERE customer_id = ?", raviId);

        assertThat(hold(ravi, haircut, "12:00")).hasStatus(HttpStatus.CREATED);
    }

    // ----- who may call, and request checks -----

    @Test
    void barbersCannotPlaceHolds() {
        assertThat(hold(arjunToken, haircut, "10:00")).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void idempotencyKeyHeaderIsRequired() {
        MvcTestResult result = mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(arjun, haircut, at("10:00")))
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(activeBookings()).isZero();
    }

    @Test
    void missingFieldsAre400() {
        MvcTestResult result = mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ravi)
                .header(HoldController.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"barberId\": " + arjun + "}")
                .exchange();

        assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(result).bodyJson().extractingPath("$.errors[*].field").asArray().contains("serviceId", "start");
    }

    // ----- helpers -----

    private MvcTestResult hold(String token, long serviceId, String localTime) {
        return holdAt(token, serviceId, at(localTime));
    }

    private MvcTestResult holdAt(String token, long serviceId, Instant start) {
        return mvc.post().uri("/api/v1/holds")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header(HoldController.IDEMPOTENCY_KEY, UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(arjun, serviceId, start))
                .exchange();
    }

    private static String body(long barberId, long serviceId, Instant start) {
        return """
                {"barberId": %d, "serviceId": %d, "start": "%s"}""".formatted(barberId, serviceId, start);
    }

    private static Instant at(String localTime) {
        return ZonedDateTime.of(MONDAY, LocalTime.parse(localTime), KOLKATA).toInstant();
    }

    private static long bookingId(MvcTestResult result) {
        String json = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        return ((Number) JsonPath.read(json, "$.bookingId")).longValue();
    }

    private int activeBookings() {
        return jdbc.queryForObject("SELECT count(*) FROM bookings WHERE status IN ('HELD', 'CONFIRMED')",
                Integer.class);
    }

    private long user(String handle, Role role) {
        return users.save(UserAccount.create(handle + "@test.local", "h", handle, role, Instant.now())).getId();
    }
}
