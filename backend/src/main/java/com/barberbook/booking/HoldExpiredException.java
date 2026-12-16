package com.barberbook.booking;

/** A HELD booking whose hold_expires_at has passed. Its own type so the API can answer HOLD_EXPIRED. */
public class HoldExpiredException extends InvalidBookingStateException {

    public HoldExpiredException(String message) {
        super(message);
    }
}
