package com.barberbook.waitlist;

import java.time.Instant;

/**
 * Published when a waitlisted customer is offered a slot; pushed to them on /user/queue/waitlist.
 * The app shows "A slot opened up! Confirm by holdExpiresAt" and confirms with POST /bookings/{bookingId}/confirm.
 */
public record WaitlistOffer(
        long entryId,
        long customerId,
        long bookingId,
        long barberId,
        long serviceId,
        Instant start,
        Instant end,
        Instant holdExpiresAt) {
}
