package com.barberbook.schedule;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.DayOfWeek;
import java.time.LocalTime;

/** A repeating pause inside a shift, for example lunch every Monday 13:00-14:00. */
@Entity
@Table(name = "barber_breaks")
public class BarberBreak extends WeeklyTimeBlock {

    protected BarberBreak() {
    }

    private BarberBreak(long barberId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        super(barberId, dayOfWeek, startTime, endTime);
    }

    public static BarberBreak create(long barberId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
        return new BarberBreak(barberId, dayOfWeek, startTime, endTime);
    }
}
