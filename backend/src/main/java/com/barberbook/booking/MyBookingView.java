package com.barberbook.booking;

import java.time.Instant;

/** One booking as the customer sees it, with names so the app doesn't need extra calls. */
public record MyBookingView(
        long id,
        BookingStatus status,
        Instant start,
        Instant end,
        Instant holdExpiresAt,
        long shopId,
        String shopName,
        String timezone,
        long barberId,
        String barberName,
        long serviceId,
        String serviceName) {
}
