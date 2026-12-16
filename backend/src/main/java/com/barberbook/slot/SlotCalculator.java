package com.barberbook.slot;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The slot engine. Turns shifts, breaks, time off and bookings into bookable start times.
 *
 * <pre>
 *  1. shifts  -> real instants for this date in the shop's zone, then merged
 *  2. busy    =  breaks + time off + bookings, sorted and merged          O(n log n)
 *  3. free    =  shifts minus busy, one sweep                             O(s + n)
 *  4. in each free gap, every 15-minute grid point where the service fits O(k), k = slots returned
 *  Total: O(n log n + k). The naive way, checking every candidate against every busy block, is O(c * n).
 * </pre>
 *
 * Start times sit on a grid anchored at local midnight (:00, :15, :30, :45), because that's what
 * customers expect. A gap that starts off the grid, such as after a break ending 14:10, begins at the
 * next grid point (14:15).
 */
public final class SlotCalculator {

    private SlotCalculator() {
    }

    public static List<Instant> availableStarts(SlotRequest request) {
        ZoneId zone = request.zone();
        LocalDate date = request.date();

        List<TimeInterval> shifts = IntervalMath.merge(
                request.shifts().stream().map(window -> toInstants(date, window, zone)).toList());

        List<TimeInterval> busy = new ArrayList<>(request.busy());
        request.breaks().forEach(window -> busy.add(toInstants(date, window, zone)));

        List<TimeInterval> free = IntervalMath.subtract(shifts, IntervalMath.merge(busy));

        Instant gridAnchor = date.atStartOfDay(zone).toInstant();
        List<Instant> starts = new ArrayList<>();
        for (TimeInterval gap : free) {
            Instant earliest = gap.start().isBefore(request.now()) ? request.now() : gap.start();
            Instant candidate = alignUp(earliest, gridAnchor, request.step());
            // The service must finish by the end of the gap: candidate + duration <= gap.end
            while (!candidate.plus(request.serviceDuration()).isAfter(gap.end())) {
                starts.add(candidate);
                candidate = candidate.plus(request.step());
            }
        }
        return starts;
    }

    /**
     * Wall-clock window on a date in a zone -> real instants.
     * ZonedDateTime handles daylight-saving changes: a time that doesn't exist (the clock jumps forward)
     * moves later by the size of the jump, and an ambiguous one (the clock goes back) takes the earlier offset.
     */
    static TimeInterval toInstants(LocalDate date, LocalTimeWindow window, ZoneId zone) {
        return new TimeInterval(
                ZonedDateTime.of(date, window.start(), zone).toInstant(),
                ZonedDateTime.of(date, window.end(), zone).toInstant());
    }

    /** Smallest grid point (anchor + k * step) that is at or after {@code time}. */
    static Instant alignUp(Instant time, Instant anchor, Duration step) {
        Duration sinceAnchor = Duration.between(anchor, time);
        if (sinceAnchor.isNegative()) {
            return anchor;
        }
        Instant floor = anchor.plus(step.multipliedBy(sinceAnchor.dividedBy(step)));
        return floor.equals(time) ? floor : floor.plus(step);
    }
}
