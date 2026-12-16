package com.barberbook.waitlist;

import com.barberbook.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/waitlist")
@PreAuthorize("hasRole('CUSTOMER')")
class WaitlistController {

    private final WaitlistService waitlistService;

    WaitlistController(WaitlistService waitlistService) {
        this.waitlistService = waitlistService;
    }

    @PostMapping
    ResponseEntity<WaitlistEntryView> join(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody JoinWaitlistRequest request) {
        WaitlistEntryView entry = waitlistService.join(CurrentUser.from(jwt), request);
        return ResponseEntity.created(URI.create("/api/v1/waitlist/" + entry.id())).body(entry);
    }

    /** Leave = mark CANCELLED (kept for history), so it's a DELETE of the membership, returning the final state. */
    @DeleteMapping("/{entryId}")
    WaitlistEntryView leave(@AuthenticationPrincipal Jwt jwt, @PathVariable long entryId) {
        return waitlistService.leave(CurrentUser.from(jwt), entryId);
    }

    @GetMapping("/me")
    List<WaitlistEntryView> mine(@AuthenticationPrincipal Jwt jwt) {
        return waitlistService.mine(CurrentUser.from(jwt));
    }
}
