package com.barberbook.hold;

import com.barberbook.booking.Booking;
import com.barberbook.booking.BookingStatus;
import java.time.Instant;

public record HoldResponse(
        long bookingId,
        long barberId,
        long serviceId,
        Instant start,
        Instant end,
        BookingStatus status,
        Instant holdExpiresAt) {

    public static HoldResponse of(Booking booking) {
        return new HoldResponse(booking.getId(), booking.getBarberId(), booking.getServiceId(),
                booking.getStartAt(), booking.getEndAt(), booking.getStatus(), booking.getHoldExpiresAt());
    }
}
