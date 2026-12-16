package com.barberbook.schedule;

import java.time.Instant;

public record TimeOffView(long id, long barberId, Instant startAt, Instant endAt) {

    public static TimeOffView of(BarberTimeOff timeOff) {
        return new TimeOffView(timeOff.getId(), timeOff.getBarberId(), timeOff.getStartAt(), timeOff.getEndAt());
    }
}
