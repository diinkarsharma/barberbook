package com.barberbook.slot;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingRepository;
import com.barberbook.schedule.BarberBreak;
import com.barberbook.schedule.BarberBreakRepository;
import com.barberbook.schedule.BarberShift;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.schedule.BarberTimeOff;
import com.barberbook.schedule.BarberTimeOffRepository;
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
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * The slots endpoint end to end against real Postgres.
 * Monday 14 Jan 2030 in Asia/Kolkata. Arjun works 10:00-13:00 with a break 11:00-11:15.
 */
@IntegrationTest
class SlotApiTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final LocalDate MONDAY = LocalDate.of(2030, 1, 14);
    private static final Instant LONG_AGO = Instant.parse("2029-01-01T00:00:00Z");

    @Autowired MockMvcTester mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TokenService tokens;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BarberShiftRepository shifts;
    @Autowired BarberBreakRepository breaks;
    @Autowired BarberTimeOffRepository timeOff;
    @Autowired BookingRepository bookings;

    long arjun;
    long haircut;      // 30 minutes
    long colour;       // 60 minutes
    long otherShopService;
    long customerId;
    String token;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.truncateAll(jdbc);
        long owner = user("owner", Role.OWNER);
        customerId = user("ravi", Role.CUSTOMER);
        token = tokens.issue(customerId, Role.CUSTOMER, "Ravi").value();

        long shop = shops.save(Shop.create(owner, "Fade Factory", KOLKATA)).getId();
        long otherShop = shops.save(Shop.create(owner, "Kings Cuts", KOLKATA)).getId();
        arjun = barbers.save(Barber.create(shop, user("arjun", Role.BARBER), "Arjun")).getId();
        haircut = services.save(ServiceOffering.create(shop, "Haircut", 30, "Rs 300")).getId();
        colour = services.save(ServiceOffering.create(shop, "Hair Colour", 60, "Rs 800")).getId();
        otherShopService = services.save(ServiceOffering.create(otherShop, "Shave", 20, "Rs 120")).getId();

        shifts.save(BarberShift.create(arjun, DayOfWeek.MONDAY, LocalTime.of(10, 0), LocalTime.of(13, 0)));
        breaks.save(BarberBreak.create(arjun, DayOfWeek.MONDAY, LocalTime.of(11, 0), LocalTime.of(11, 15)));
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    @Test
    void emptyDayRespectsShiftAndBreak() {
        MvcTestResult result = slots(arjun, haircut, MONDAY);

        assertThat(result).hasStatusOk();
        assertThat(result).bodyJson().extractingPath("$.timezone").isEqualTo("Asia/Kolkata");
        assertThat(result).bodyJson().extractingPath("$.durationMinutes").isEqualTo(30);
        assertThat(localStarts(result)).containsExactly(
                "10:00", "10:15", "10:30",                         // 10:30-11:00 touches the break
                "11:15", "11:30", "11:45", "12:00", "12:15", "12:30");
    }

    @Test
    void slotHasStartAndEndAsUtcInstants() {
        MvcTestResult result = slots(arjun, haircut, MONDAY);

        // 10:00 IST = 04:30 UTC; a 30-minute haircut ends 05:00 UTC.
        assertThat(result).bodyJson().extractingPath("$.slots[0].start").isEqualTo("2030-01-14T04:30:00Z");
        assertThat(result).bodyJson().extractingPath("$.slots[0].end").isEqualTo("2030-01-14T05:00:00Z");
    }

    @Test
    void heldAndConfirmedBookingsBlockButCancelledDoesNot() {
        saveBooking("10:00", "10:30", Status.HELD);
        saveBooking("12:00", "12:30", Status.CONFIRMED);
        saveBooking("11:30", "12:00", Status.CANCELLED);

        assertThat(localStarts(slots(arjun, haircut, MONDAY))).containsExactly(
                "10:30",
                "11:15", "11:30",                                  // cancelled 11:30 is free again
                "12:30");
    }

    @Test
    void timeOffBlocksItsHours() {
        timeOff.save(BarberTimeOff.create(arjun, at("10:00"), at("11:00")));

        assertThat(localStarts(slots(arjun, haircut, MONDAY)))
                .containsExactly("11:15", "11:30", "11:45", "12:00", "12:15", "12:30");
    }

    @Test
    void longerServiceGetsFewerSlots() {
        // 60 minutes: 10:00-11:00 fits before the break; after it, starts up to 12:00.
        assertThat(localStarts(slots(arjun, colour, MONDAY)))
                .containsExactly("10:00", "11:15", "11:30", "11:45", "12:00");
    }

    @Test
    void dayWithoutShiftHasNoSlots() {
        assertThat(localStarts(slots(arjun, haircut, MONDAY.plusDays(1)))).isEmpty();   // Tuesday
    }

    @Test
    void pastDayHasNoSlots() {
        assertThat(localStarts(slots(arjun, haircut, LocalDate.of(2020, 1, 13)))).isEmpty();   // a Monday
    }

    @Test
    void serviceFromAnotherShopIs404() {
        assertThat(slots(arjun, otherShopService, MONDAY)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void unknownOrInactiveBarberIs404() {
        assertThat(slots(999_999, haircut, MONDAY)).hasStatus(HttpStatus.NOT_FOUND);

        jdbc.update("UPDATE barbers SET active = false WHERE id = ?", arjun);
        assertThat(slots(arjun, haircut, MONDAY)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void missingOrBadParametersAre400() {
        assertThat(get("/api/v1/barbers/" + arjun + "/slots?serviceId=" + haircut)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get("/api/v1/barbers/" + arjun + "/slots?date=2030-01-14")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(get("/api/v1/barbers/" + arjun + "/slots?serviceId=" + haircut + "&date=14-01-2030"))
                .hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void requiresLogin() {
        assertThat(mvc.get().uri("/api/v1/barbers/" + arjun + "/slots?serviceId=" + haircut + "&date=2030-01-14"))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    // ----- helpers -----

    private enum Status { HELD, CONFIRMED, CANCELLED }

    private void saveBooking(String start, String end, Status status) {
        Booking booking = Booking.hold(arjun, customerId, haircut, at(start), at(end), LONG_AGO,
                Duration.ofDays(3650));
        if (status != Status.HELD) {
            booking.confirm(LONG_AGO);
        }
        if (status == Status.CANCELLED) {
            booking.cancel();
        }
        bookings.save(booking);
    }

    private MvcTestResult slots(long barberId, long serviceId, LocalDate date) {
        return get("/api/v1/barbers/" + barberId + "/slots?serviceId=" + serviceId + "&date=" + date);
    }

    private MvcTestResult get(String uri) {
        return mvc.get().uri(uri).header(HttpHeaders.AUTHORIZATION, "Bearer " + token).exchange();
    }

    /** Turns the response's UTC starts back into shop-local "HH:mm" strings for readable assertions. */
    private static List<String> localStarts(MvcTestResult result) {
        String body = new String(result.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);
        List<String> starts = JsonPath.read(body, "$.slots[*].start");
        return starts.stream()
                .map(s -> LocalTime.ofInstant(Instant.parse(s), KOLKATA).toString())
                .toList();
    }

    private static Instant at(String localTime) {
        return ZonedDateTime.of(MONDAY, LocalTime.parse(localTime), KOLKATA).toInstant();
    }

    private long user(String handle, Role role) {
        return users.save(UserAccount.create(handle + "@test.local", "h", handle, role, LONG_AGO)).getId();
    }
}
