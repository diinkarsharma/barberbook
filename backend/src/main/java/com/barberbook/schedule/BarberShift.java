package com.barberbook.schedule;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** When a barber works, for example every Monday 09:00-18:00. */
@Entity
@Table(name = "barber_shifts")
public class BarberShift extends WeeklyTimeBlock {

    protected BarberShift() {
    }

    private BarberShift(long barberId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        super(barberId, dayOfWeek, startTime, endTime);
    }

    public static BarberShift create(long barberId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        return new BarberShift(barberId, dayOfWeek, startTime, endTime);
    }
}
