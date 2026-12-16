package com.barberbook.slot;

import java.time.Instant;

/** A start time that fits the barber's schedule for this service, and the end time it implies. */
public record BookableTime(long barberId, long serviceId, Instant start, Instant end) {
}
