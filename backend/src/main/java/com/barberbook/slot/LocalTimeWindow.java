package com.barberbook.slot;

import java.time.LocalTime;
import java.util.Objects;

/** A wall-clock window inside one day, such as a 10:00-19:00 shift or a 13:30-14:15 break. */
public record LocalTimeWindow(LocalTime start, LocalTime end) {

    public LocalTimeWindow {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("start must be before end: " + start + " .. " + end);
        }
    }

    public static LocalTimeWindow of(String start, String end) {
        return new LocalTimeWindow(LocalTime.parse(start), LocalTime.parse(end));
    }
}
