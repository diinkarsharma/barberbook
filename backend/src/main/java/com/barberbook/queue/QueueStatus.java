package com.barberbook.queue;

/**
 * <pre>
 *   WAITING ──barber takes them──► IN_CHAIR ──haircut finished──► DONE
 *      └──didn't wait / no-show──► LEFT
 * </pre>
 */
public enum QueueStatus {
    WAITING,
    IN_CHAIR,
    DONE,
    LEFT
}
