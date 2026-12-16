package com.barberbook.waitlist;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

/**
 * Body of POST /api/v1/waitlist. barberId may be left out (null) for "any barber in the shop".
 * date is the shop-local day, "yyyy-MM-dd".
 */
public record JoinWaitlistRequest(
        @Positive Long barberId,
        @NotNull @Positive Long serviceId,
        @NotNull LocalDate date) {
}
