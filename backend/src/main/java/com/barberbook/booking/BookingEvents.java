package com.barberbook.booking;

import java.time.Instant;

/**
 * Things that happened to a booking. Published inside the transaction; listeners that touch other systems
 * (Redis, WebSockets, the waitlist) use @TransactionalEventListener(AFTER_COMMIT), so they only react to
 * changes that really happened.
 */
public final class BookingEvents {

    private BookingEvents() {
    }

    /** HELD -> CONFIRMED. The hold timer is no longer needed. */
    public record Confirmed(long bookingId) {
    }

    /**
     * A previously active booking stopped blocking time (CONFIRMED -> CANCELLED, or HELD -> EXPIRED).
     * The waitlist (B17) listens to offer the freed time to the next customer.
     */
    public record SlotFreed(long bookingId, long customerId, long barberId, long serviceId,
                            Instant start, Instant end, BookingStatus newStatus) {
    }
}
