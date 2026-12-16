package com.barberbook.booking;

/**
 * Lifecycle of a booking.
 * <pre>
 *   HELD ──confirm──► CONFIRMED ──cancel──► CANCELLED
 *    │                    │
 *    └──expire──► EXPIRED └──(after the visit)──► COMPLETED
 * </pre>
 * Only HELD and CONFIRMED block the barber's time (see the no_overlap constraint).
 */
public enum BookingStatus {
    HELD,
    CONFIRMED,
    CANCELLED,
    EXPIRED,
    COMPLETED
}
