package com.barberbook.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.barberbook.DatabaseCleaner;
import com.barberbook.IntegrationTest;
import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingRepository;
import com.barberbook.booking.BookingStatus;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.ServiceOffering;
import com.barberbook.shop.ServiceOfferingRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.user.Role;
import com.barberbook.user.UserAccount;
import com.barberbook.user.UserAccountRepository;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Two "people" read the same booking, both change it, both save.
 * The second save must fail instead of silently overwriting the first.
 * Not @Transactional: each step needs its own real, committed transaction.
 */
@IntegrationTest
class OptimisticLockingTest {

    private static final Instant NOW = Instant.parse("2030-01-15T03:00:00Z");

    @Autowired TransactionTemplate tx;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository users;
    @Autowired ShopRepository shops;
    @Autowired BarberRepository barbers;
    @Autowired ServiceOfferingRepository services;
    @Autowired BookingRepository bookings;

    long bookingId;

    @BeforeEach
    void createHeldBooking() {
        DatabaseCleaner.truncateAll(jdbc);
        bookingId = tx.execute(status -> {
            long ownerId = users.save(UserAccount.create("owner@test.local", "h", "Owner", Role.OWNER, NOW)).getId();
            long customerId = users.save(UserAccount.create("ravi@test.local", "h", "Ravi", Role.CUSTOMER, NOW)).getId();
            long barberUser = users.save(UserAccount.create("arjun@test.local", "h", "Arjun", Role.BARBER, NOW)).getId();
            long shopId = shops.save(Shop.create(ownerId, "Fade Factory", Shop.DEFAULT_TIMEZONE)).getId();
            long barberId = barbers.save(Barber.create(shopId, barberUser, "Arjun")).getId();
            long serviceId = services.save(ServiceOffering.create(shopId, "Haircut", 30, "Rs 300")).getId();
            Instant start = Instant.parse("2030-01-15T04:30:00Z");
            return bookings.save(Booking.hold(barberId, customerId, serviceId,
                    start, start.plus(Duration.ofMinutes(30)), NOW, Duration.ofMinutes(5))).getId();
        });
    }

    @AfterEach
    void cleanUp() {
        DatabaseCleaner.truncateAll(jdbc);
    }

    @Test
    void secondWriterWithStaleCopyIsRejected() {
        // Both read version 0, each in its own transaction (like two HTTP requests).
        Booking customerCopy = tx.execute(s -> bookings.findById(bookingId).orElseThrow());
        Booking sweeperCopy = tx.execute(s -> bookings.findById(bookingId).orElseThrow());

        // The customer confirms first: UPDATE ... SET version = 1 WHERE id = ? AND version = 0 -> 1 row.
        customerCopy.confirm(NOW);
        tx.executeWithoutResult(s -> bookings.save(customerCopy));

        // The sweeper still holds version 0. Saving a detached copy makes Hibernate re-read the row,
        // see version 1 != 0, and throw before sending any UPDATE. (If two transactions were both
        // live, the second "UPDATE ... WHERE version = 0" would match 0 rows and fail the same way.)
        sweeperCopy.expire();
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> bookings.save(sweeperCopy)))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Booking finalState = tx.execute(s -> bookings.findById(bookingId).orElseThrow());
        assertThat(finalState.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
        assertThat(finalState.getVersion()).isEqualTo(1);
    }
}
