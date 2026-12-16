package com.barberbook.slot;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A half-open span of real time, [start, end): start included, end excluded.
 * Same meaning as the '[)' tstzrange in the database, so 10:00-10:30 and 10:30-11:00 do not overlap.
 */
public record TimeInterval(Instant start, Instant end) {

    public TimeInterval {
        Objects.requireNonNull(start, "start");
        Objects.requireNonNull(end, "end");
        if (!start.isBefore(end)) {
            throw new IllegalArgumentException("start must be before end: " + start + " .. " + end);
        }
    }

    public Duration length() {
        return Duration.between(start, end);
    }

    /** a.start < b.end AND b.start < a.end. Touching intervals do not overlap. */
    public boolean overlaps(TimeInterval other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }

    public boolean contains(TimeInterval other) {
        return !other.start.isBefore(start) && !other.end.isAfter(end);
    }
}
