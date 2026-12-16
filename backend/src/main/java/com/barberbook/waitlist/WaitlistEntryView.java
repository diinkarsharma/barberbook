package com.barberbook.waitlist;

import java.time.Instant;
import java.time.LocalDate;

/** barberId and barberName are null for "any barber". */
public record WaitlistEntryView(
        long id,
        long shopId,
        String shopName,
        Long barberId,
        String barberName,
        long serviceId,
        String serviceName,
        LocalDate date,
        WaitlistStatus status,
        Long offeredBookingId,
        Instant joinedAt) {
}
