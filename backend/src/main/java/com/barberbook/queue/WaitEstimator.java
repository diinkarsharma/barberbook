package com.barberbook.queue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The walk-in wait-time formula, as a pure function (no database, no clock):
 * <pre>
 *   wait(i) = (earliest barber free - now)  +  (sum of service minutes of everyone ahead of i) / activeBarbers
 * </pre>
 * Example: 2 barbers, Arjun free in 10 min, Bala free now -> earliest = 0.
 * Queue 30, 15, 30 min -> waits 0, 15, 23 (22.5 rounded up).
 * It's an estimate: it spreads the work ahead evenly over the barbers and ignores booked appointments.
 */
public final class WaitEstimator {

    private WaitEstimator() {
    }

    /**
     * @param now                now
     * @param barberFreeAt       one entry per active, on-shift barber: when they'll be free (now if free already)
     * @param waitingDurations   service durations of the WAITING people, in queue order
     * @return one estimated wait per waiting person, in whole minutes rounded up; null each if no barber is on shift
     */
    public static List<Long> estimateMinutes(Instant now, List<Instant> barberFreeAt, List<Duration> waitingDurations) {
        if (barberFreeAt.isEmpty()) {
            return Collections.nCopies(waitingDurations.size(), null);
        }
        Instant earliest = Collections.min(barberFreeAt);
        long firstChairSeconds = Math.max(0, Duration.between(now, earliest).toSeconds());
        int barbers = barberFreeAt.size();

        List<Long> waits = new ArrayList<>(waitingDurations.size());
        long aheadSeconds = 0;
        for (Duration duration : waitingDurations) {
            double waitSeconds = firstChairSeconds + (double) aheadSeconds / barbers;
            waits.add((long) Math.ceil(waitSeconds / 60.0));
            aheadSeconds += duration.toSeconds();
        }
        return waits;
    }
}
