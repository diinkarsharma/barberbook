package com.barberbook.booking;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Plain unit tests: no Spring, no database. They run in milliseconds. */
class BookingTest {

    private static final Instant NOW = Instant.parse("2030-01-15T04:00:00Z");
    private static final Instant START = Instant.parse("2030-01-15T04:30:00Z");
    private static final Instant END = Instant.parse("2030-01-15T05:00:00Z");
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);

    private Booking newHold() {
        return Booking.hold(1L, 2L, 3L, START, END, NOW, FIVE_MINUTES);
    }

    @Test
    void holdStartsHeldAndExpiresAfterTtl() {
        Booking booking = newHold();

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.HELD);
        assertThat(booking.getHoldExpiresAt()).isEqualTo(NOW.plus(FIVE_MINUTES));
        assertThat(booking.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void confirmBeforeExpiryWorks() {
        Booking booking = newHold();

        booking.confirm(NOW.plus(Duration.ofMinutes(4)));

        assertThat(booking.getStatus()).isEqualTo(BookingStatus.CONFIRMED);
    }

    @Test
    void confirmExactlyAtExpiryFails() {
        Booking booking = newHold();

        assertThatThrownBy(() -> booking.confirm(NOW.plus(FIVE_MINUTES)))
                .isInstanceOf(InvalidBookingStateException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void confirmTwiceFails() {
        Booking booking = newHold();
        booking.confirm(NOW);

        assertThatThrownBy(() -> booking.confirm(NOW))
                .isInstanceOf(InvalidBookingStateException.class)
                .hasMessageContaining("CONFIRMED");
    }

    @Test
    void cancelOnlyFromConfirmed() {
        Booking held = newHold();
        assertThatThrownBy(held::cancel).isInstanceOf(InvalidBookingStateException.class);

        Booking confirmed = newHold();
        confirmed.confirm(NOW);
        confirmed.cancel();
        assertThat(confirmed.getStatus()).isEqualTo(BookingStatus.CANCELLED);
    }

    @Test
    void expireOnlyFromHeld() {
        Booking held = newHold();
        held.expire();
        assertThat(held.getStatus()).isEqualTo(BookingStatus.EXPIRED);

        assertThatThrownBy(held::expire).isInstanceOf(InvalidBookingStateException.class);
    }

    @Test
    void expiredHoldCannotBeConfirmed() {
        Booking booking = newHold();
        booking.expire();

        assertThatThrownBy(() -> booking.confirm(NOW)).isInstanceOf(InvalidBookingStateException.class);
    }

    @Test
    void invalidTimesAreRejected() {
        assertThatThrownBy(() -> Booking.hold(1L, 2L, 3L, END, START, NOW, FIVE_MINUTES))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Booking.hold(1L, 2L, 3L, START, END, NOW, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
