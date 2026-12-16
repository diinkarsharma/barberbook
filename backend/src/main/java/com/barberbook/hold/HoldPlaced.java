package com.barberbook.hold;

import java.time.Instant;

/** Published inside the hold transaction; handled only after that transaction commits. */
public record HoldPlaced(long bookingId, Instant expiresAt) {
}
