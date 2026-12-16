package com.barberbook.waitlist;

/**
 * <pre>
 *   WAITING ──slot freed, offered──► OFFERED ──offer confirmed──► BOOKED
 *      │                                │
 *      └──customer leaves──► CANCELLED ◄┘ offer not confirmed in time (the line moves on)
 * </pre>
 */
public enum WaitlistStatus {
    WAITING,
    OFFERED,
    BOOKED,
    CANCELLED
}
