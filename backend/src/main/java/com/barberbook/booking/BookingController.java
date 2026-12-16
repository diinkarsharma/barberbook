package com.barberbook.booking;

import com.barberbook.security.CurrentUser;
import java.time.LocalDate;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
class BookingController {

    private final BookingService bookingService;

    BookingController(BookingService bookingService) {
        this.bookingService = bookingService;
    }

    /** Needs an Idempotency-Key header: IdempotencyFilter protects this path (documented here for Swagger). */
    @io.swagger.v3.oas.annotations.Parameter(name = "Idempotency-Key", required = true,
            in = io.swagger.v3.oas.annotations.enums.ParameterIn.HEADER,
            description = "Unique per user action, reused on retries (e.g. a UUID)")
    @PostMapping("/api/v1/bookings/{bookingId}/confirm")
    @PreAuthorize("hasRole('CUSTOMER')")
    MyBookingView confirm(@AuthenticationPrincipal Jwt jwt, @PathVariable long bookingId) {
        return bookingService.confirm(CurrentUser.from(jwt), bookingId);
    }

    /** Cancelling twice gives 409 the second time: the state machine allows it only once. */
    @PostMapping("/api/v1/bookings/{bookingId}/cancel")
    @PreAuthorize("hasRole('CUSTOMER')")
    MyBookingView cancel(@AuthenticationPrincipal Jwt jwt, @PathVariable long bookingId) {
        return bookingService.cancel(CurrentUser.from(jwt), bookingId);
    }

    @GetMapping("/api/v1/bookings/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    List<MyBookingView> myBookings(@AuthenticationPrincipal Jwt jwt) {
        return bookingService.myBookings(CurrentUser.from(jwt));
    }

    /** Gate 1: staff role. Gate 2 (own barber, or owner of the shop) is in the service. */
    @GetMapping("/api/v1/barbers/{barberId}/bookings")
    @PreAuthorize("hasAnyRole('BARBER', 'OWNER')")
    DayView dayView(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                    @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return bookingService.dayView(CurrentUser.from(jwt), barberId, date);
    }
}
