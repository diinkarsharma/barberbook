package com.barberbook.slot;

import java.time.LocalDate;
import java.util.List;

/**
 * Slots for one barber, one service, one shop-local day.
 * Example: {"barberId":3,"serviceId":5,"date":"2030-01-14","timezone":"Asia/Kolkata",
 *           "durationMinutes":45,"slots":[{"start":"2030-01-14T06:30:00Z","end":"2030-01-14T07:15:00Z"}]}
 */
public record SlotsResponse(
        long barberId,
        long serviceId,
        LocalDate date,
        String timezone,
        int durationMinutes,
        List<SlotView> slots) {
}
