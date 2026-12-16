package com.barberbook.slot;

import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Any logged-in user may look up free slots. */
@RestController
class SlotController {

    private final SlotService slotService;

    SlotController(SlotService slotService) {
        this.slotService = slotService;
    }

    /**
     * GET /api/v1/barbers/3/slots?serviceId=5&date=2030-01-14
     * {@code date} is the shop-local calendar day, ISO format (yyyy-MM-dd).
     */
    @GetMapping("/api/v1/barbers/{barberId}/slots")
    SlotsResponse slots(@PathVariable long barberId,
                        @RequestParam long serviceId,
                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return slotService.findSlots(barberId, serviceId, date);
    }
}
