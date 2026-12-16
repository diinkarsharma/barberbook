package com.barberbook.live;

import com.barberbook.booking.BookingEvents;
import com.barberbook.booking.BookingStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Tells a customer, live, that their hold has expired, so the app can stop the countdown and say so.
 * AFTER_COMMIT: only push what really happened.
 */
@Component
class BookingNotifier {

    static final String BOOKINGS_QUEUE = "/queue/bookings";

    private final LiveUpdates live;

    BookingNotifier(LiveUpdates live) {
        this.live = live;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onSlotFreed(BookingEvents.SlotFreed event) {
        if (event.newStatus() == BookingStatus.EXPIRED) {
            live.toUser(event.customerId(), BOOKINGS_QUEUE, new BookingUpdate(event.bookingId(), BookingStatus.EXPIRED));
        }
    }
}
