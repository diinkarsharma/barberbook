package com.barberbook.schedule;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

/**
 * Body for a one-off absence between two real instants, in ISO-8601 with an offset or Z.
 * JSON example: {"startAt": "2030-01-20T04:30:00Z", "endAt": "2030-01-20T12:30:00Z"}
 */
public record TimeOffRequest(
        @NotNull Instant startAt,
        @NotNull Instant endAt) {

    @AssertTrue(message = "startAt must be before endAt")
    public boolean isTimeRangeValid() {
        return startAt == null || endAt == null || startAt.isBefore(endAt);
    }
}
