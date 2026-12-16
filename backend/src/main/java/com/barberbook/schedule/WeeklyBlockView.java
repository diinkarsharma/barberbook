package com.barberbook.schedule;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record WeeklyBlockView(long id, long barberId, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {

    public static WeeklyBlockView of(WeeklyTimeBlock block) {
        return new WeeklyBlockView(block.getId(), block.getBarberId(), block.getDayOfWeek(),
                block.getStartTime(), block.getEndTime());
    }
}
