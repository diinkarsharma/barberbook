package com.barberbook.hold;

import com.barberbook.booking.BookingRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

/**
 * Path 2, the safety net: asks the DATABASE (the source of truth) for HELD rows past hold_expires_at
 * and expires them one by one. Catches everything the Redis path missed: app restarts, Redis outages,
 * lost pub/sub messages, timers that were never set.
 * Each booking is expired in its own transaction, so one failure never blocks the others.
 */
@Component
public class HoldSweeper {

    private static final Logger log = LoggerFactory.getLogger(HoldSweeper.class);
    static final int BATCH_SIZE = 100;
    private static final int MAX_BATCHES_PER_RUN = 50;

    private final BookingRepository bookings;
    private final HoldExpiryService expiry;
    private final Clock clock;

    public HoldSweeper(BookingRepository bookings, HoldExpiryService expiry, Clock clock) {
        this.bookings = bookings;
        this.expiry = expiry;
        this.clock = clock;
    }

    /** Returns how many holds this run expired. */
    public int sweep() {
        Instant now = clock.instant();
        Set<Long> attempted = new HashSet<>();
        int expired = 0;
        for (int batch = 0; batch < MAX_BATCHES_PER_RUN; batch++) {
            List<Long> due = bookings.findDueHoldIds(now, Limit.of(BATCH_SIZE));
            if (!attempted.addAll(due)) {
                break;                                      // nothing new: empty, or only rows that failed before
            }
            for (long id : due) {
                try {
                    if (expiry.expireIfDue(id, HoldExpiryService.Source.SWEEPER)) {
                        expired++;
                    }
                } catch (OptimisticLockingFailureException e) {
                    log.debug("Hold {} changed concurrently while sweeping", id);
                } catch (RuntimeException e) {
                    log.warn("Sweeper could not expire hold {}: {}", id, e.toString());
                }
            }
            if (due.size() < BATCH_SIZE) {
                break;
            }
        }
        if (expired > 0) {
            log.info("Sweeper expired {} hold(s)", expired);
        }
        return expired;
    }
}
