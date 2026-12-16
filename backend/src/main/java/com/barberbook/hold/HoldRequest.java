package com.barberbook.hold;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Instant;

/**
 * Body of POST /api/v1/holds.
 * {@code start} is one of the "start" values returned by the slots endpoint, for example "2030-01-14T04:30:00Z".
 * There is no customer id: the customer is always the caller, taken from the token.
 */
public record HoldRequest(
        @NotNull @Positive Long barberId,
        @NotNull @Positive Long serviceId,
        @NotNull Instant start) {
}
