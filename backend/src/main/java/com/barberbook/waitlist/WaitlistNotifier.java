package com.barberbook.waitlist;

import com.barberbook.live.LiveUpdates;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Pushes "a slot opened up for you" to the customer, after the offer has committed. */
@Component
class WaitlistNotifier {

    static final String WAITLIST_QUEUE = "/queue/waitlist";

    private final LiveUpdates live;

    WaitlistNotifier(LiveUpdates live) {
        this.live = live;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    void onOffer(WaitlistOffer offer) {
        live.toUser(offer.customerId(), WAITLIST_QUEUE, offer);
    }
}
