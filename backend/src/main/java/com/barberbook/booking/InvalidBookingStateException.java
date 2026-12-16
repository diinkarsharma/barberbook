package com.barberbook.booking;

/** Thrown when a booking is asked to make a move its current status doesn't allow. */
public class InvalidBookingStateException extends RuntimeException {

    public InvalidBookingStateException(String message) {
        super(message);
    }
}
