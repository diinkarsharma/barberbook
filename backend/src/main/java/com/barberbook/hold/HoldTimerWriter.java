package com.barberbook.hold;

import com.barberbook.booking.BookingEvents;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Keeps the Redis timers "hold:{id}" in step with the database, always AFTER the transaction has committed.
 * <ul>
 *   <li>Hold placed: set the timer with the remaining TTL.</li>
 *   <li>Hold confirmed: delete the timer, so no expiry event fires for a confirmed booking.</li>
 * </ul>
 * Failures are only logged: the database row is the truth. A missing timer is covered by the sweeper (B15),
 * and a leftover timer is harmless because the expiry listener only expires bookings that are still HELD.
 */
@Component
class HoldTimerWriter {

    private static final Logger log = LoggerFactory.getLogger(HoldTimerWriter.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    HoldTimerWriter(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onHoldPlaced(HoldPlaced event) {
        Duration ttl = Duration.between(clock.instant(), event.expiresAt());
        if (ttl.isNegative() || ttl.isZero()) {
            return;
        }
        try {
            redis.opsForValue().set(HoldKeys.forBooking(event.bookingId()), Long.toString(event.bookingId()), ttl);
        } catch (RuntimeException e) {
            log.warn("Could not set Redis hold timer for booking {}; the sweeper will expire it. Cause: {}",
                    event.bookingId(), e.toString());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onConfirmed(BookingEvents.Confirmed event) {
        try {
            redis.delete(HoldKeys.forBooking(event.bookingId()));
        } catch (RuntimeException e) {
            log.warn("Could not delete Redis hold timer for confirmed booking {}; its expiry will be ignored. Cause: {}",
                    event.bookingId(), e.toString());
        }
    }
}
