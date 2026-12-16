package com.barberbook.slot;

import java.time.Instant;

/** One bookable slot. The client shows it in the shop's time zone, which is in the response. */
public record SlotView(Instant start, Instant end) {
}
