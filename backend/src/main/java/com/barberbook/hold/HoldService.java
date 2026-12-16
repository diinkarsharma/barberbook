package com.barberbook.hold;

import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingLocks;
import com.barberbook.booking.BookingRepository;
import com.barberbook.booking.BookingStatus;
import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import com.barberbook.common.error.NotFoundException;
import com.barberbook.config.BarberBookProperties;
import com.barberbook.security.CurrentUser;
import com.barberbook.slot.BookableTime;
import com.barberbook.slot.SlotService;
import com.barberbook.user.UserAccountRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Places a 5-minute hold on a slot.
 * <pre>
 *  1. Schedule check (Java):  is this start inside a shift, not on a break/time off, on the grid, not past?
 *  2. Lock the customer row:  so "count my holds, then add one" can't race for the same customer
 *  3. Hold cap (Java):        at most N active holds per customer
 *  4. Lock the barber:        advisory lock, so same-barber inserts take turns (no constraint deadlocks)
 *  5. INSERT HELD booking:    the no_overlap constraint decides if the time is free (409 SLOT_TAKEN if not)
 *  6. After commit:           Redis timer hold:{id} with the same TTL
 * </pre>
 */
@Service
public class HoldService {

    private final SlotService slots;
    private final BookingRepository bookings;
    private final BookingLocks bookingLocks;
    private final UserAccountRepository users;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final Duration holdTtl;
    private final int maxActivePerCustomer;

    public HoldService(SlotService slots, BookingRepository bookings, BookingLocks bookingLocks,
                       UserAccountRepository users, ApplicationEventPublisher events,
                       Clock clock, BarberBookProperties properties) {
        this.slots = slots;
        this.bookings = bookings;
        this.bookingLocks = bookingLocks;
        this.users = users;
        this.events = events;
        this.clock = clock;
        this.holdTtl = properties.holds().ttl();
        this.maxActivePerCustomer = properties.holds().maxActivePerCustomer();
    }

    @Transactional
    public HoldResponse placeHold(CurrentUser caller, HoldRequest request) {
        BookableTime time = slots.requireBookableStart(request.barberId(), request.serviceId(), request.start());

        users.lockById(caller.id()).orElseThrow(() -> new NotFoundException("User", caller.id()));
        Instant now = clock.instant();
        long activeHolds = bookings.countByCustomerIdAndStatusAndHoldExpiresAtAfter(
                caller.id(), BookingStatus.HELD, now);
        if (activeHolds >= maxActivePerCustomer) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.HOLD_LIMIT_REACHED,
                    "You already have " + activeHolds + " active holds. Confirm or let one expire first.");
        }

        // Same-barber writers take turns from here until commit. Lock order is always customer row, then barber.
        bookingLocks.lockBarberForBooking(time.barberId());

        // No "is it free?" query on purpose. With IDENTITY ids Hibernate sends the INSERT right here;
        // if another active booking overlaps, Postgres raises 23P01 and GlobalExceptionHandler returns 409 SLOT_TAKEN.
        Booking booking = bookings.saveAndFlush(Booking.hold(time.barberId(), caller.id(), time.serviceId(),
                time.start(), time.end(), now, holdTtl));

        events.publishEvent(new HoldPlaced(booking.getId(), booking.getHoldExpiresAt()));
        return HoldResponse.of(booking);
    }
}
