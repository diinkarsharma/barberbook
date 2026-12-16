package com.barberbook.hold;

import com.barberbook.security.CurrentUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

@RestController
class HoldController {

    public static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final HoldService holdService;

    HoldController(HoldService holdService) {
        this.holdService = holdService;
    }

    /**
     * Customers only. The Idempotency-Key header is required now; B13 makes it replay-safe
     * (same key -> same response, no second booking).
     */
    @PostMapping("/api/v1/holds")
    @PreAuthorize("hasRole('CUSTOMER')")
    ResponseEntity<HoldResponse> placeHold(@AuthenticationPrincipal Jwt jwt,
                                           @RequestHeader(IDEMPOTENCY_KEY) @NotBlank @Size(max = 255) String key,
                                           @Valid @RequestBody HoldRequest request) {
        HoldResponse hold = holdService.placeHold(CurrentUser.from(jwt), request);
        return ResponseEntity.created(URI.create("/api/v1/bookings/" + hold.bookingId())).body(hold);
    }
}
