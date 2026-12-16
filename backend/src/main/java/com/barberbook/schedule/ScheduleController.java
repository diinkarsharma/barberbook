package com.barberbook.schedule;

import com.barberbook.security.CurrentUser;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Schedule editor for barbers and owners.
 * Gate 1 (role) is the class-level @PreAuthorize. Gate 2 (ownership) runs in ScheduleService.
 */
@RestController
@RequestMapping("/api/v1/barbers/{barberId}")
@PreAuthorize("hasAnyRole('BARBER', 'OWNER')")
class ScheduleController {

    private final ScheduleService schedules;

    ScheduleController(ScheduleService schedules) {
        this.schedules = schedules;
    }

    // ----- shifts -----

    @GetMapping("/shifts")
    List<WeeklyBlockView> listShifts(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId) {
        return schedules.listShifts(CurrentUser.from(jwt), barberId);
    }

    @PostMapping("/shifts")
    ResponseEntity<WeeklyBlockView> addShift(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                                             @Valid @RequestBody WeeklyBlockRequest request) {
        WeeklyBlockView created = schedules.addShift(CurrentUser.from(jwt), barberId, request);
        return ResponseEntity.created(URI.create("/api/v1/barbers/" + barberId + "/shifts/" + created.id()))
                .body(created);
    }

    @PutMapping("/shifts/{shiftId}")
    WeeklyBlockView updateShift(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                                @PathVariable long shiftId, @Valid @RequestBody WeeklyBlockRequest request) {
        return schedules.updateShift(CurrentUser.from(jwt), barberId, shiftId, request);
    }

    @DeleteMapping("/shifts/{shiftId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteShift(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId, @PathVariable long shiftId) {
        schedules.deleteShift(CurrentUser.from(jwt), barberId, shiftId);
    }

    // ----- breaks -----

    @GetMapping("/breaks")
    List<WeeklyBlockView> listBreaks(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId) {
        return schedules.listBreaks(CurrentUser.from(jwt), barberId);
    }

    @PostMapping("/breaks")
    ResponseEntity<WeeklyBlockView> addBreak(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                                             @Valid @RequestBody WeeklyBlockRequest request) {
        WeeklyBlockView created = schedules.addBreak(CurrentUser.from(jwt), barberId, request);
        return ResponseEntity.created(URI.create("/api/v1/barbers/" + barberId + "/breaks/" + created.id()))
                .body(created);
    }

    @PutMapping("/breaks/{breakId}")
    WeeklyBlockView updateBreak(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                                @PathVariable long breakId, @Valid @RequestBody WeeklyBlockRequest request) {
        return schedules.updateBreak(CurrentUser.from(jwt), barberId, breakId, request);
    }

    @DeleteMapping("/breaks/{breakId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteBreak(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId, @PathVariable long breakId) {
        schedules.deleteBreak(CurrentUser.from(jwt), barberId, breakId);
    }

    // ----- time off -----

    @GetMapping("/time-off")
    List<TimeOffView> listTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId) {
        return schedules.listTimeOff(CurrentUser.from(jwt), barberId);
    }

    @PostMapping("/time-off")
    ResponseEntity<TimeOffView> addTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                                           @Valid @RequestBody TimeOffRequest request) {
        TimeOffView created = schedules.addTimeOff(CurrentUser.from(jwt), barberId, request);
        return ResponseEntity.created(URI.create("/api/v1/barbers/" + barberId + "/time-off/" + created.id()))
                .body(created);
    }

    @PutMapping("/time-off/{timeOffId}")
    TimeOffView updateTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                              @PathVariable long timeOffId, @Valid @RequestBody TimeOffRequest request) {
        return schedules.updateTimeOff(CurrentUser.from(jwt), barberId, timeOffId, request);
    }

    @DeleteMapping("/time-off/{timeOffId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTimeOff(@AuthenticationPrincipal Jwt jwt, @PathVariable long barberId,
                       @PathVariable long timeOffId) {
        schedules.deleteTimeOff(CurrentUser.from(jwt), barberId, timeOffId);
    }
}
