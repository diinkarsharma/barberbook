package com.barberbook.live;

import com.barberbook.booking.BookingStatus;

/** Pushed on /user/queue/bookings when one of your bookings changes without you asking (e.g. a hold expired). */
public record BookingUpdate(long bookingId, BookingStatus status) {
}
