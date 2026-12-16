package com.barberbook.hold;

import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingEvents;
import com.barberbook.booking.BookingRepository;
import com.barberbook.booking.BookingStatus;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The ONE place that turns a HELD booking into EXPIRED. Both the Redis listener and the sweeper call it.
 * It is idempotent: calling it twice, or for a booking that was confirmed meanwhile, changes nothing.
 */
@Service
public class HoldExpiryService {

    private static final Logger log = LoggerFactory.getLogger(HoldExpiryService.class);

    /** Who noticed the expiry. Only used for logs, so we can see which path did the work. */
    public enum Source { REDIS_EVENT, SWEEPER }

    private final BookingRepository bookings;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public HoldExpiryService(BookingRepository bookings, ApplicationEventPublisher events, Clock clock) {
        this.bookings = bookings;
        this.events = events;
        this.clock = clock;
    }

    /**
     * Expires the hold if, and only if, it is still HELD and its hold_expires_at has passed by the database's
     * own record. Returns true if this call did the expiry.
     * A concurrent confirm or a second expirer makes the @Version check fail; the caller treats that as
     * "someone else handled it".
     */
    @Transactional
    public boolean expireIfDue(long bookingId, Source source) {
        Booking booking = bookings.findById(bookingId).orElse(null);
        if (booking == null || booking.getStatus() != BookingStatus.HELD) {
            return false;                                   // gone, confirmed, or already expired
        }
        if (!booking.isHoldExpired(clock.instant())) {
            return false;                                   // not due by the database's clock; the sweeper will retry
        }
        booking.expire();
        bookings.saveAndFlush(booking);
        events.publishEvent(new BookingEvents.SlotFreed(booking.getId(), booking.getCustomerId(), booking.getBarberId(),
                booking.getServiceId(), booking.getStartAt(), booking.getEndAt(), BookingStatus.EXPIRED));
        log.info("Expired hold {} (noticed by {})", bookingId, source);
        return true;
    }
}
