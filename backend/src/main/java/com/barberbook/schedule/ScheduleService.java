package com.barberbook.schedule;

import com.barberbook.common.error.ApiException;
import com.barberbook.common.error.ErrorCode;
import com.barberbook.common.error.NotFoundException;
import com.barberbook.security.CurrentUser;
import java.util.List;
import java.util.function.Function;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Create, read, update and delete shifts, breaks and time off.
 * Every method starts with the ownership gate, and every child id (a shift, break or time-off id)
 * is checked to belong to the barber in the URL, so /barbers/{mine}/shifts/{someoneElsesShift} can't work.
 */
@Service
@Transactional
public class ScheduleService {

    private final BarberAccessPolicy access;
    private final BarberShiftRepository shifts;
    private final BarberBreakRepository breaks;
    private final BarberTimeOffRepository timeOff;

    public ScheduleService(BarberAccessPolicy access, BarberShiftRepository shifts,
                           BarberBreakRepository breaks, BarberTimeOffRepository timeOff) {
        this.access = access;
        this.shifts = shifts;
        this.breaks = breaks;
        this.timeOff = timeOff;
    }

    // ----- shifts -----

    @Transactional(readOnly = true)
    public List<WeeklyBlockView> listShifts(CurrentUser caller, long barberId) {
        return list(caller, barberId, shifts);
    }

    public WeeklyBlockView addShift(CurrentUser caller, long barberId, WeeklyBlockRequest request) {
        return add(caller, barberId, request, shifts, "shift",
                r -> BarberShift.create(barberId, r.dayOfWeek(), r.startTime(), r.endTime()));
    }

    public WeeklyBlockView updateShift(CurrentUser caller, long barberId, long shiftId, WeeklyBlockRequest request) {
        return update(caller, barberId, shiftId, request, shifts, "Shift");
    }

    public void deleteShift(CurrentUser caller, long barberId, long shiftId) {
        delete(caller, barberId, shiftId, shifts, "Shift");
    }

    // ----- breaks -----

    @Transactional(readOnly = true)
    public List<WeeklyBlockView> listBreaks(CurrentUser caller, long barberId) {
        return list(caller, barberId, breaks);
    }

    public WeeklyBlockView addBreak(CurrentUser caller, long barberId, WeeklyBlockRequest request) {
        return add(caller, barberId, request, breaks, "break",
                r -> BarberBreak.create(barberId, r.dayOfWeek(), r.startTime(), r.endTime()));
    }

    public WeeklyBlockView updateBreak(CurrentUser caller, long barberId, long breakId, WeeklyBlockRequest request) {
        return update(caller, barberId, breakId, request, breaks, "Break");
    }

    public void deleteBreak(CurrentUser caller, long barberId, long breakId) {
        delete(caller, barberId, breakId, breaks, "Break");
    }

    // ----- time off -----

    @Transactional(readOnly = true)
    public List<TimeOffView> listTimeOff(CurrentUser caller, long barberId) {
        access.requireCanManage(caller, barberId);
        return timeOff.findByBarberIdOrderByStartAtAsc(barberId).stream().map(TimeOffView::of).toList();
    }

    public TimeOffView addTimeOff(CurrentUser caller, long barberId, TimeOffRequest request) {
        access.requireCanManage(caller, barberId);
        return TimeOffView.of(timeOff.save(BarberTimeOff.create(barberId, request.startAt(), request.endAt())));
    }

    public TimeOffView updateTimeOff(CurrentUser caller, long barberId, long timeOffId, TimeOffRequest request) {
        access.requireCanManage(caller, barberId);
        BarberTimeOff entry = requireOwnedTimeOff(barberId, timeOffId);
        entry.change(request.startAt(), request.endAt());
        return TimeOffView.of(entry);
    }

    public void deleteTimeOff(CurrentUser caller, long barberId, long timeOffId) {
        access.requireCanManage(caller, barberId);
        timeOff.delete(requireOwnedTimeOff(barberId, timeOffId));
    }

    // ----- shared logic for shifts and breaks -----

    private <T extends WeeklyTimeBlock> List<WeeklyBlockView> list(
            CurrentUser caller, long barberId, WeeklyTimeBlockRepository<T> repository) {
        access.requireCanManage(caller, barberId);
        return repository.findByBarberIdOrderByDayOfWeekAscStartTimeAsc(barberId).stream()
                .map(WeeklyBlockView::of).toList();
    }

    private <T extends WeeklyTimeBlock> WeeklyBlockView add(
            CurrentUser caller, long barberId, WeeklyBlockRequest request,
            WeeklyTimeBlockRepository<T> repository, String kind, Function<WeeklyBlockRequest, T> factory) {
        access.requireCanManage(caller, barberId);
        rejectOverlap(barberId, request, repository, null, kind);
        return WeeklyBlockView.of(repository.save(factory.apply(request)));
    }

    private <T extends WeeklyTimeBlock> WeeklyBlockView update(
            CurrentUser caller, long barberId, long blockId, WeeklyBlockRequest request,
            WeeklyTimeBlockRepository<T> repository, String kind) {
        access.requireCanManage(caller, barberId);
        T block = requireOwnedBlock(barberId, blockId, repository, kind);
        rejectOverlap(barberId, request, repository, blockId, kind.toLowerCase());
        block.change(request.dayOfWeek(), request.startTime(), request.endTime());
        return WeeklyBlockView.of(block);   // saved automatically at commit (dirty checking)
    }

    private <T extends WeeklyTimeBlock> void delete(
            CurrentUser caller, long barberId, long blockId, WeeklyTimeBlockRepository<T> repository, String kind) {
        access.requireCanManage(caller, barberId);
        repository.delete(requireOwnedBlock(barberId, blockId, repository, kind));
    }

    /**
     * Two blocks on the same day overlap when each starts before the other ends:
     * {@code a.start < b.end && b.start < a.end}. Touching (09:00-13:00 and 13:00-18:00) is allowed.
     * This is an app-level check, which can race. That's acceptable here: only the barber and their owner
     * edit one schedule, and an overlapping pair would only merge into one longer shift in the slot engine.
     */
    private <T extends WeeklyTimeBlock> void rejectOverlap(
            long barberId, WeeklyBlockRequest request, WeeklyTimeBlockRepository<T> repository,
            Long ignoreId, String kind) {
        boolean overlaps = repository.findByBarberIdAndDayOfWeekOrderByStartTimeAsc(barberId, request.dayOfWeek())
                .stream()
                .filter(existing -> !existing.getId().equals(ignoreId))
                .anyMatch(existing -> request.startTime().isBefore(existing.getEndTime())
                        && existing.getStartTime().isBefore(request.endTime()));
        if (overlaps) {
            throw new ApiException(HttpStatus.CONFLICT, ErrorCode.SCHEDULE_OVERLAP,
                    "This " + kind + " overlaps another " + kind + " on " + request.dayOfWeek() + ".");
        }
    }

    /** 404 (not 403) when the id belongs to another barber: don't confirm that someone else's row exists. */
    private static <T extends WeeklyTimeBlock> T requireOwnedBlock(
            long barberId, long blockId, WeeklyTimeBlockRepository<T> repository, String kind) {
        return repository.findById(blockId)
                .filter(block -> block.getBarberId() == barberId)
                .orElseThrow(() -> new NotFoundException(kind, blockId));
    }

    private BarberTimeOff requireOwnedTimeOff(long barberId, long timeOffId) {
        return timeOff.findById(timeOffId)
                .filter(entry -> entry.getBarberId() == barberId)
                .orElseThrow(() -> new NotFoundException("Time off", timeOffId));
    }
}
