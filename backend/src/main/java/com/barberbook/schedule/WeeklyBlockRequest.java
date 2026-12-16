package com.barberbook.schedule;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.DayOfWeek;
import java.time.LocalTime;

/**
 * Body for creating or changing a shift or a break, in shop-local wall-clock time.
 * JSON example: {"dayOfWeek": "MONDAY", "startTime": "09:00", "endTime": "18:00"}
 */
public record WeeklyBlockRequest(
        @NotNull DayOfWeek dayOfWeek,
        @NotNull LocalTime startTime,
        @NotNull LocalTime endTime) {

    /** A rule across two fields. Reported as field "timeRangeValid" when it fails. */
    @AssertTrue(message = "startTime must be before endTime (blocks cannot cross midnight)")
    public boolean isTimeRangeValid() {
        return startTime == null || endTime == null || startTime.isBefore(endTime);
    }
}
