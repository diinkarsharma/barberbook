package com.barberbook.waitlist;

import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingEvents;
import com.barberbook.booking.BookingLocks;
import com.barberbook.booking.BookingRepository;
import com.barberbook.booking.BookingStatus;
import com.barberbook.common.error.ApiException;
import com.barberbook.config.BarberBookProperties;
import com.barberbook.hold.HoldPlaced;
import com.barberbook.shop.Barber;
import com.barberbook.shop.BarberRepository;
import com.barberbook.shop.Shop;
import com.barberbook.shop.ShopRepository;
import com.barberbook.slot.BookableTime;
import com.barberbook.slot.SlotService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Offers freed slots to the waitlist. Runs in its OWN transaction (REQUIRES_NEW) because it is called after the
 * transaction that freed the slot has already committed; a failure here can't undo the cancel or the expiry.
 */
@Service
public class WaitlistOfferService {

    private static final Logger log = LoggerFactory.getLogger(WaitlistOfferService.class);

    private final WaitlistRepository waitlist;
    private final BookingRepository bookings;
    private final BarberRepository barbers;
    private final ShopRepository shops;
    private final SlotService slots;
    private final BookingLocks bookingLocks;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final Duration offerTtl;

    public WaitlistOfferService(WaitlistRepository waitlist, BookingRepository bookings, BarberRepository barbers,
                                ShopRepository shops, SlotService slots, BookingLocks bookingLocks,
                                ApplicationEventPublisher events, Clock clock, BarberBookProperties properties) {
        this.waitlist = waitlist;
        this.bookings = bookings;
        this.barbers = barbers;
        this.shops = shops;
        this.slots = slots;
        this.bookingLocks = bookingLocks;
        this.events = events;
        this.clock = clock;
        this.offerTtl = properties.holds().waitlistOfferTtl();
    }

    /**
     * If the freed booking was itself a waitlist offer that expired, that entry lapses (CANCELLED) and the line
     * moves on. Its own transaction, so it is saved even if making the next offer fails.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void lapseOfferIfAny(BookingEvents.SlotFreed freed) {
        if (freed.newStatus() != BookingStatus.EXPIRED) {
            return;
        }
        waitlist.findByOfferedBookingIdAndStatus(freed.bookingId(), WaitlistStatus.OFFERED).ifPresent(lapsed -> {
            lapsed.offerLapsed();
            log.info("Waitlist entry {} let its offer (booking {}) expire", lapsed.getId(), freed.bookingId());
        });
    }

    /**
     * 1. Find the oldest matching WAITING entry (row-locked, SKIP LOCKED).
     * 2. Check the time still fits the barber's schedule for THEIR service, and isn't in the past.
     * 3. Take the barber lock and insert a HELD booking with a 10-minute expiry. The no_overlap constraint
     *    still decides: if someone took the time in the meantime, the insert fails and nothing is offered.
     * 4. Mark the entry OFFERED; after commit, the Redis timer is set and the customer is told live.
     * Returns the offer made, if any.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<WaitlistOffer> offerFreedSlot(BookingEvents.SlotFreed freed) {
        Instant now = clock.instant();
        if (!freed.start().isAfter(now)) {
            return Optional.empty();                                       // freed time is already in the past
        }
        Barber barber = barbers.findById(freed.barberId()).filter(Barber::isActive).orElse(null);
        if (barber == null) {
            return Optional.empty();
        }
        Shop shop = shops.findById(barber.getShopId()).orElseThrow();
        LocalDate date = LocalDate.ofInstant(freed.start(), shop.getTimezone());
        long gapMinutes = Duration.between(freed.start(), freed.end()).toMinutes();

        Optional<WaitlistEntry> next = waitlist.lockNextCandidate(date, shop.getId(), barber.getId(), gapMinutes,
                freed.customerId());
        if (next.isEmpty()) {
            return Optional.empty();
        }
        WaitlistEntry entry = next.get();

        BookableTime time;
        try {
            time = slots.requireBookableStart(barber.getId(), entry.getServiceId(), freed.start());
        } catch (ApiException e) {
            log.info("Freed slot {} no longer fits the schedule for waitlist entry {}", freed.start(), entry.getId());
            return Optional.empty();
        }

        bookingLocks.lockBarberForBooking(barber.getId());
        Booking hold = bookings.saveAndFlush(Booking.hold(barber.getId(), entry.getCustomerId(), entry.getServiceId(),
                time.start(), time.end(), now, offerTtl));
        entry.offer(hold.getId());

        WaitlistOffer offer = new WaitlistOffer(entry.getId(), entry.getCustomerId(), hold.getId(), barber.getId(),
                entry.getServiceId(), hold.getStartAt(), hold.getEndAt(), hold.getHoldExpiresAt());
        events.publishEvent(new HoldPlaced(hold.getId(), hold.getHoldExpiresAt()));   // Redis timer after commit
        events.publishEvent(offer);                                                   // live push after commit
        log.info("Offered booking {} ({}) to waitlist entry {}", hold.getId(), hold.getStartAt(), entry.getId());
        return Optional.of(offer);
    }

    /** OFFERED -> BOOKED when the customer confirms the offered hold. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markBookedIfOffer(long bookingId) {
        waitlist.findByOfferedBookingIdAndStatus(bookingId, WaitlistStatus.OFFERED).ifPresent(WaitlistEntry::markBooked);
    }
}
