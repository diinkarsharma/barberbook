package com.barberbook.queue;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * Body of POST /api/v1/shops/{shopId}/queue/{entryId}/status.
 * status: IN_CHAIR, DONE or LEFT. barberId: who takes them; a barber always takes them themselves,
 * an owner must say which barber.
 */
public record UpdateQueueStatusRequest(
        @NotNull QueueStatus status,
        @Positive Long barberId) {

    @AssertTrue(message = "status must be IN_CHAIR, DONE or LEFT")
    public boolean isTargetStatusAllowed() {
        return status != QueueStatus.WAITING;
    }
}
