package com.barberbook.slot;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;

/**
 * Everything the slot engine needs for one barber on one day. No database, no Spring:
 * the caller (SlotService, B10) loads the data, the engine only calculates.
 *
 * @param zone            the shop's time zone; shifts and breaks are wall-clock times in this zone
 * @param date            the shop-local day to calculate
 * @param shifts          that day's working hours
 * @param breaks          that day's repeating breaks
 * @param busy            real-time blocks: time off and HELD/CONFIRMED bookings overlapping the day
 * @param serviceDuration how long the chosen service takes
 * @param step            grid size for start times (15 minutes)
 * @param now             current instant; no start before it is offered
 */
public record SlotRequest(
        ZoneId zone,
        LocalDate date,
        List<LocalTimeWindow> shifts,
        List<LocalTimeWindow> breaks,
        List<TimeInterval> busy,
        Duration serviceDuration,
        Duration step,
        Instant now) {

    public SlotRequest {
        Objects.requireNonNull(zone, "zone");
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(now, "now");
        shifts = List.copyOf(shifts);
        breaks = List.copyOf(breaks);
        busy = List.copyOf(busy);
        requirePositive(serviceDuration, "serviceDuration");
        requirePositive(step, "step");
    }

    private static void requirePositive(Duration duration, String name) {
        Objects.requireNonNull(duration, name);
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException(name + " must be positive");
        }
    }
}
