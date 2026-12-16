package com.barberbook.booking;

import java.time.LocalDate;
import java.util.List;

public record DayView(long barberId, String barberName, LocalDate date, String timezone, List<DayViewBooking> bookings) {
}
