package com.barberbook.queue;

import java.time.Instant;
import java.util.List;

/**
 * The whole live queue of one shop: what /topic/shops/{id}/queue broadcasts on every change.
 * Only IN_CHAIR and WAITING people are listed. Names are shortened ("Ravi K.") because everyone watching sees them.
 */
public record QueueView(long shopId, int barbersOnShift, Instant computedAt, List<Entry> entries) {

    /**
     * @param estimatedWaitMinutes for WAITING people; null if nobody is on shift (or for IN_CHAIR people)
     */
    public record Entry(
            long entryId,
            int ticket,
            String displayName,
            String serviceName,
            int durationMinutes,
            QueueStatus status,
            String barberName,
            Long estimatedWaitMinutes) {
    }
}
