package com.barberbook.queue;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Body of POST /api/v1/shops/{shopId}/queue. The customer's name comes from their account. */
public record JoinQueueRequest(@NotNull @Positive Long serviceId) {
}
