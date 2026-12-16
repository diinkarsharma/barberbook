package com.barberbook.queue;

import com.barberbook.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/shops/{shopId}/queue")
class QueueController {

    private final QueueService queueService;

    QueueController(QueueService queueService) {
        this.queueService = queueService;
    }

    /** Any logged-in user. Live updates: subscribe to /topic/shops/{shopId}/queue. */
    @GetMapping
    QueueView view(@PathVariable long shopId) {
        return queueService.view(shopId);
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    ResponseEntity<JoinQueueResponse> join(@AuthenticationPrincipal Jwt jwt, @PathVariable long shopId,
                                           @Valid @RequestBody JoinQueueRequest request) {
        JoinQueueResponse joined = queueService.join(CurrentUser.from(jwt), shopId, request);
        return ResponseEntity.created(URI.create("/api/v1/shops/" + shopId + "/queue/" + joined.entryId()))
                .body(joined);
    }

    /** Gate 1: staff role. Gate 2 (staff of THIS shop) is in the service. */
    @PostMapping("/{entryId}/status")
    @PreAuthorize("hasAnyRole('BARBER', 'OWNER')")
    QueueView updateStatus(@AuthenticationPrincipal Jwt jwt, @PathVariable long shopId, @PathVariable long entryId,
                           @Valid @RequestBody UpdateQueueStatusRequest request) {
        return queueService.updateStatus(CurrentUser.from(jwt), shopId, entryId, request);
    }
}
