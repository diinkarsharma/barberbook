package com.barberbook.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.barberbook.IntegrationTest;
import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingRepository;
import com.barberbook.booking.BookingStatus;
import com.barberbook.schedule.BarberShift;
import com.barberbook.schedule.BarberShiftRepository;
import com.barberbook.schedule.BarberTimeOff;
import com.barberbook.schedule.BarberTimeOffRepository;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import jakarta.persistence.EntityManager;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves each entity, clears Hibernate's memory, and reads it back from Postgres.
 * "flush + clear" matters: without it, Hibernate would hand back the same Java object from its cache
 * and the test would prove nothing about the database.
 */
@IntegrationTest
@Transactional
class EntityMappingTest {

    private static final Instant NOW = Instant.parse("2030-01-15T03:00:00Z");

    @Autowired EntityManager em;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BarberShiftRepository shifts;
    @Autowired BarberTimeOffRepository timeOff;
    @Autowired BookingRepository bookings;

    long customerId;
    long barberId;
    long otherBarberId;
    long serviceId;

    @BeforeEach
    void createShop() {
        long ownerId = users.save(UserAccount.create("owner@test.local", "hash", "Owner", Role.OWNER, NOW)).getId();
        customerId = users.save(UserAccount.create("ravi@test.local", "hash", "Ravi", Role.CUSTOMER, NOW)).getId();
        long shopId = shops.save(Shop.create(ownerId, "Fade Factory", Shop.DEFAULT_TIMEZONE)).getId();
        barberId = barbers.save(Barber.create(shopId,
                users.save(UserAccount.create("arjun@test.local", "hash", "Arjun", Role.BARBER, NOW)).getId(),
                "Arjun")).getId();
        otherBarberId = barbers.save(Barber.create(shopId,
                users.save(UserAccount.create("bala@test.local", "hash", "Bala", Role.BARBER, NOW)).getId(),
                "Bala")).getId();
        serviceId = services.save(ServiceOffering.create(shopId, "Haircut", 30, "Rs 300")).getId();
    }

    private void flushAndClear() {
        em.flush();
        em.clear();
    }

    @Test
    void userEmailIsStoredLowerCaseAndFoundByNormalisedEmail() {
        users.save(UserAccount.create("  Priya@Example.COM ", "hash", "Priya", Role.CUSTOMER, NOW));
        flushAndClear();

        UserAccount loaded = users.findByEmail(UserAccount.normalizeEmail("PRIYA@example.com")).orElseThrow();
        assertThat(loaded.getEmail()).isEqualTo("priya@example.com");
        assertThat(loaded.getRole()).isEqualTo(Role.CUSTOMER);
        assertThat(loaded.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void shopTimezoneRoundTrips() {
        long ownerId = users.findByEmail("owner@test.local").orElseThrow().getId();
        long id = shops.save(Shop.create(ownerId, "London Cuts", ZoneId.of("Europe/London"))).getId();
        flushAndClear();

        assertThat(shops.findById(id).orElseThrow().getTimezone()).isEqualTo(ZoneId.of("Europe/London"));
    }

    @Test
    void shiftStoresIsoDayNumberMondayIsOne() {
        long id = shifts.save(BarberShift.create(barberId, DayOfWeek.MONDAY,
                LocalTime.of(9, 0), LocalTime.of(18, 0))).getId();
        flushAndClear();

        Integer stored = jdbc.queryForObject("SELECT day_of_week FROM barber_shifts WHERE id = ?", Integer.class, id);
        assertThat(stored).isEqualTo(1);

        List<BarberShift> monday = shifts.findByBarberIdAndDayOfWeekOrderByStartTimeAsc(barberId, DayOfWeek.MONDAY);
        assertThat(monday).singleElement().satisfies(s -> {
            assertThat(s.getStartTime()).isEqualTo(LocalTime.of(9, 0));
            assertThat(s.getEndTime()).isEqualTo(LocalTime.of(18, 0));
        });
    }

    @Test
    void bookingRoundTripsWithInstantsStatusAndVersion() {
        Instant start = Instant.parse("2030-01-15T04:30:00Z");
        Booking saved = bookings.save(Booking.hold(barberId, customerId, serviceId,
                start, start.plus(Duration.ofMinutes(30)), NOW, Duration.ofMinutes(5)));
        flushAndClear();

        Booking loaded = bookings.findById(saved.getId()).orElseThrow();
        assertThat(loaded.getStatus()).isEqualTo(BookingStatus.HELD);
        assertThat(loaded.getStartAt()).isEqualTo(start);
        assertThat(loaded.getHoldExpiresAt()).isEqualTo(NOW.plus(Duration.ofMinutes(5)));
        assertThat(loaded.getVersion()).isZero();
    }

    @Test
    void versionIncreasesOnEveryUpdate() {
        Instant start = Instant.parse("2030-01-15T04:30:00Z");
        long id = bookings.save(Booking.hold(barberId, customerId, serviceId,
                start, start.plus(Duration.ofMinutes(30)), NOW, Duration.ofMinutes(5))).getId();
        flushAndClear();

        Booking booking = bookings.findById(id).orElseThrow();
        booking.confirm(NOW);
        flushAndClear();

        assertThat(bookings.findById(id).orElseThrow().getVersion()).isEqualTo(1);
    }

    @Test
    void findActiveOverlappingReturnsOnlyClashingActiveBookingsOfThatBarber() {
        Booking tenToTenThirty = saveConfirmed(barberId, "04:30", "05:00");   // 10:00-10:30 IST
        saveConfirmed(barberId, "05:00", "05:30");                            // touches the window's end
        Booking cancelled = saveConfirmed(barberId, "04:00", "04:30");
        cancelled.cancel();
        saveConfirmed(otherBarberId, "04:30", "05:00");                       // different barber
        flushAndClear();

        // Window 09:45-10:30 IST
        List<Booking> found = bookings.findActiveOverlapping(barberId,
                Instant.parse("2030-01-15T04:15:00Z"), Instant.parse("2030-01-15T05:00:00Z"));

        assertThat(found).extracting(Booking::getId).containsExactly(tenToTenThirty.getId());
    }

    @Test
    void findOverlappingTimeOff() {
        timeOff.save(BarberTimeOff.create(barberId,
                Instant.parse("2030-01-15T00:00:00Z"), Instant.parse("2030-01-16T00:00:00Z")));
        timeOff.save(BarberTimeOff.create(barberId,
                Instant.parse("2030-02-01T00:00:00Z"), Instant.parse("2030-02-02T00:00:00Z")));
        flushAndClear();

        List<BarberTimeOff> found = timeOff.findOverlapping(barberId,
                Instant.parse("2030-01-15T03:30:00Z"), Instant.parse("2030-01-15T12:30:00Z"));

        assertThat(found).singleElement()
                .extracting(BarberTimeOff::getStartAt).isEqualTo(Instant.parse("2030-01-15T00:00:00Z"));
    }

    private Booking saveConfirmed(long barber, String startUtc, String endUtc) {
        Booking booking = Booking.hold(barber, customerId, serviceId,
                Instant.parse("2030-01-15T" + startUtc + ":00Z"),
                Instant.parse("2030-01-15T" + endUtc + ":00Z"), NOW, Duration.ofMinutes(5));
        booking.confirm(NOW);
        return bookings.save(booking);
    }
}
