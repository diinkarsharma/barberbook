package com.barberbook.booking;

import java.time.Instant;

/** One booking in the barber's day view. Shows the customer's name: only the barber and shop owner see this. */
public record DayViewBooking(
        long id,
        BookingStatus status,
        Instant start,
        Instant end,
        Instant holdExpiresAt,
        String serviceName,
        String customerName) {
}
