package com.barberbook.waitlist;

import com.barberbook.booking.BookingEvents;
import com.barberbook.common.error.SqlStates;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Wires booking events to the waitlist. Runs AFTER the cancel/expiry/confirm has committed.
 * Everything is caught here: the cancel or expiry has already happened and must not look failed to its
 * caller because the waitlist had a problem. (An exception thrown after commit would reach the caller.)
 */
@Component
class WaitlistListener {

    private static final Logger log = LoggerFactory.getLogger(WaitlistListener.class);

    private final WaitlistOfferService offers;

    WaitlistListener(WaitlistOfferService offers) {
        this.offers = offers;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onSlotFreed(BookingEvents.SlotFreed event) {
        try {
            offers.lapseOfferIfAny(event);
        } catch (RuntimeException e) {
            log.warn("Could not lapse waitlist offer for booking {}: {}", event.bookingId(), e.toString());
        }
        try {
            offers.offerFreedSlot(event);
        } catch (DataIntegrityViolationException e) {
            if (SqlStates.EXCLUSION_VIOLATION.equals(SqlStates.of(e))) {
                log.info("Freed slot of booking {} was taken by someone else before the waitlist offer", event.bookingId());
            } else {
                log.warn("Waitlist offer for booking {} failed: {}", event.bookingId(), e.toString());
            }
        } catch (RuntimeException e) {
            log.warn("Waitlist offer for booking {} failed: {}", event.bookingId(), e.toString());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onConfirmed(BookingEvents.Confirmed event) {
        try {
            offers.markBookedIfOffer(event.bookingId());
        } catch (RuntimeException e) {
            log.warn("Could not mark waitlist entry for booking {} as BOOKED: {}", event.bookingId(), e.toString());
        }
    }
}
