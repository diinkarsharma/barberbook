package com.barberbook.slot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Pure unit tests: no Spring, no database. All times are shop-local (Asia/Kolkata) to keep them readable.
 * Monday 14 January 2030. "now" is the day before, unless a test says otherwise.
 */
class SlotCalculatorTest {

    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");
    private static final LocalDate MONDAY = LocalDate.of(2030, 1, 14);
    private static final Instant DAY_BEFORE = at(MONDAY.minusDays(1), "09:00");
    private static final Duration STEP = Duration.ofMinutes(15);
    private static final List<TimeInterval> NOTHING_BUSY = List.of();

    // ----- the basic grid -----

    @Test
    void emptyShiftOffersEveryQuarterHourWhereTheServiceFits() {
        List<String> slots = slots(shift("10:00", "12:00"), none(), NOTHING_BUSY, 30);

        // 11:30 + 30 min = 12:00 = shift end: fits exactly. 11:45 would end at 12:15: doesn't.
        assertThat(slots).containsExactly("10:00", "10:15", "10:30", "10:45", "11:00", "11:15", "11:30");
    }

    @Test
    void noShiftMeansNoSlots() {
        assertThat(slots(none(), none(), NOTHING_BUSY, 30)).isEmpty();
    }

    @Test
    void shiftStartingOffTheGridBeginsAtNextQuarterHour() {
        assertThat(slots(shift("09:10", "10:00"), none(), NOTHING_BUSY, 30)).containsExactly("09:15", "09:30");
    }

    // ----- breaks -----

    @Test
    void breakBlocksOverlappingSlotsButTouchingIsAllowed() {
        List<String> slots = slots(shift("10:00", "14:00"), shift("12:00", "12:30"), NOTHING_BUSY, 30);

        assertThat(slots)
                .contains("11:30")                       // ends 12:00, exactly when the break starts
                .contains("12:30")                       // starts exactly when the break ends
                .doesNotContain("11:45", "12:00", "12:15");
    }

    @Test
    void breakEndingOffTheGridResumesAtNextQuarterHour() {
        // Arjun's demo lunch: 13:30-14:15 is on the grid; 13:30-14:10 is not.
        assertThat(slots(shift("13:00", "15:00"), shift("13:30", "14:10"), NOTHING_BUSY, 30))
                .containsExactly("13:00", "14:15", "14:30");
    }

    // ----- bookings -----

    @Test
    void bookingEdgesTouchingIsOkOverlappingIsNot() {
        List<String> slots = slots(shift("10:00", "12:00"), none(), busy("11:00", "11:30"), 30);

        assertThat(slots)
                .contains("10:30")                       // 10:30-11:00 touches the booking's start
                .contains("11:30")                       // 11:30-12:00 touches the booking's end
                .doesNotContain("10:45")                 // 10:45-11:15 overlaps
                .doesNotContain("11:00", "11:15");       // inside the booking
    }

    @Test
    void serviceTooLongForTheGapIsNotOffered() {
        // Free gap between bookings: 10:30-11:15 = 45 minutes.
        List<TimeInterval> bookings = new ArrayList<>(busy("10:00", "10:30"));
        bookings.addAll(busy("11:15", "12:00"));

        assertThat(slots(shift("10:00", "12:00"), none(), bookings, 60)).isEmpty();
        assertThat(slots(shift("10:00", "12:00"), none(), bookings, 45)).containsExactly("10:30");
    }

    @Test
    void variableServiceDurationsGiveDifferentSlots() {
        LocalTimeWindow[] day = shift("10:00", "11:00");

        assertThat(slots(day, none(), NOTHING_BUSY, 15)).containsExactly("10:00", "10:15", "10:30", "10:45");
        assertThat(slots(day, none(), NOTHING_BUSY, 45)).containsExactly("10:00", "10:15");
        assertThat(slots(day, none(), NOTHING_BUSY, 60)).containsExactly("10:00");
        assertThat(slots(day, none(), NOTHING_BUSY, 75)).isEmpty();
    }

    // ----- time off -----

    @Test
    void timeOffCoveringTheDayRemovesEverything() {
        List<TimeInterval> holiday = List.of(new TimeInterval(at(MONDAY, "00:00"), at(MONDAY.plusDays(1), "00:00")));

        assertThat(slots(shift("10:00", "19:00"), none(), holiday, 30)).isEmpty();
    }

    @Test
    void partialTimeOffOnlyBlocksItsHours() {
        assertThat(slots(shift("10:00", "12:00"), none(), busy("10:00", "11:00"), 30))
                .containsExactly("11:00", "11:15", "11:30");
    }

    @Test
    void timeOffSpanningSeveralDaysStillWorksForThisDay() {
        List<TimeInterval> trip = List.of(new TimeInterval(
                at(MONDAY.minusDays(2), "12:00"), at(MONDAY, "11:00")));

        assertThat(slots(shift("10:00", "12:00"), none(), trip, 30)).containsExactly("11:00", "11:15", "11:30");
    }

    // ----- overlapping inputs -----

    @Test
    void overlappingBreaksBookingsAndTimeOffAreMergedCorrectly() {
        // Busy: break 12:00-12:30, booking 12:15-13:00, time off 12:45-13:15 -> one block 12:00-13:15.
        List<TimeInterval> other = new ArrayList<>(busy("12:15", "13:00"));
        other.addAll(busy("12:45", "13:15"));

        List<String> slots = slots(shift("11:00", "14:00"), shift("12:00", "12:30"), other, 30);

        assertThat(slots).containsExactly("11:00", "11:15", "11:30", "13:15", "13:30");
    }

    @Test
    void splitShiftHasNoSlotsInTheMiddle() {
        LocalTimeWindow[] split = {LocalTimeWindow.of("09:00", "10:00"), LocalTimeWindow.of("16:00", "17:00")};

        assertThat(slots(split, none(), NOTHING_BUSY, 30))
                .containsExactly("09:00", "09:15", "09:30", "16:00", "16:15", "16:30");
    }

    @Test
    void busyTimeOutsideTheShiftChangesNothing() {
        List<TimeInterval> evening = busy("20:00", "21:00");

        assertThat(slots(shift("10:00", "11:00"), none(), evening, 30))
                .containsExactly("10:00", "10:15", "10:30");
    }

    // ----- now -----

    @Test
    void pastTimesAreExcludedAndTheNextQuarterHourIsFirst() {
        Instant now = at(MONDAY, "11:07");

        assertThat(slots(shift("10:00", "12:00"), none(), NOTHING_BUSY, 30, now)).containsExactly("11:15", "11:30");
    }

    @Test
    void slotStartingExactlyNowIsStillOffered() {
        assertThat(slots(shift("10:00", "11:00"), none(), NOTHING_BUSY, 30, at(MONDAY, "10:15")))
                .containsExactly("10:15", "10:30");
    }

    @Test
    void wholeDayInThePastHasNoSlots() {
        assertThat(slots(shift("10:00", "19:00"), none(), NOTHING_BUSY, 30, at(MONDAY.plusDays(1), "08:00"))).isEmpty();
    }

    // ----- time zones -----

    @Test
    void wallClockTimesBecomeTheRightInstants() {
        List<Instant> starts = SlotCalculator.availableStarts(request(KOLKATA, MONDAY,
                List.of(LocalTimeWindow.of("10:00", "10:30")), List.of(), List.of(), 30, DAY_BEFORE));

        // 10:00 in India (UTC+05:30) is 04:30 UTC.
        assertThat(starts).containsExactly(Instant.parse("2030-01-14T04:30:00Z"));
    }

    @Test
    void daylightSavingDayInLondonUsesTheNewOffset() {
        // 31 March 2030: UK clocks jump from 01:00 GMT to 02:00 BST. A 09:00 shift is 08:00 UTC that day.
        ZoneId london = ZoneId.of("Europe/London");
        LocalDate dstDay = LocalDate.of(2030, 3, 31);

        List<Instant> starts = SlotCalculator.availableStarts(request(london, dstDay,
                List.of(LocalTimeWindow.of("09:00", "10:00")), List.of(), List.of(), 30,
                Instant.parse("2030-03-30T00:00:00Z")));

        assertThat(starts).first().isEqualTo(Instant.parse("2030-03-31T08:00:00Z"));
        assertThat(starts.stream().map(i -> LocalTime.ofInstant(i, london).toString()))
                .containsExactly("09:00", "09:15", "09:30");
    }

    // ----- a busy day, to check the whole thing end to end -----

    @Test
    void arjunsBusyMonday() {
        // Shift 10:00-19:00, lunch 13:30-14:15, bookings 10:00-10:30, 11:00-12:00, 17:30-19:00. 45-minute service.
        List<TimeInterval> bookings = new ArrayList<>(busy("10:00", "10:30"));
        bookings.addAll(busy("11:00", "12:00"));
        bookings.addAll(busy("17:30", "19:00"));

        List<String> slots = slots(shift("10:00", "19:00"), shift("13:30", "14:15"), bookings, 45);

        assertThat(slots).containsExactly(
                // gap 10:30-11:00 (30 min): a 45-minute service doesn't fit
                // gap 12:00-13:30
                "12:00", "12:15", "12:30", "12:45",
                // gap 14:15-17:30
                "14:15", "14:30", "14:45", "15:00", "15:15", "15:30", "15:45", "16:00", "16:15", "16:30", "16:45");
    }

    @Test
    void invalidRequestsAreRejected() {
        assertThatThrownBy(() -> request(KOLKATA, MONDAY, List.of(), List.of(), List.of(), 0, DAY_BEFORE))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> LocalTimeWindow.of("12:00", "10:00"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ----- helpers -----

    private static List<String> slots(LocalTimeWindow[] shifts, LocalTimeWindow[] breaks,
                                      List<TimeInterval> busy, int minutes) {
        return slots(shifts, breaks, busy, minutes, DAY_BEFORE);
    }

    private static List<String> slots(LocalTimeWindow[] shifts, LocalTimeWindow[] breaks,
                                      List<TimeInterval> busy, int minutes, Instant now) {
        return SlotCalculator.availableStarts(request(KOLKATA, MONDAY, List.of(shifts), List.of(breaks), busy,
                        minutes, now))
                .stream()
                .map(instant -> LocalTime.ofInstant(instant, KOLKATA).toString())
                .toList();
    }

    private static SlotRequest request(ZoneId zone, LocalDate date, List<LocalTimeWindow> shifts,
                                       List<LocalTimeWindow> breaks, List<TimeInterval> busy,
                                       int minutes, Instant now) {
        return new SlotRequest(zone, date, shifts, breaks, busy, Duration.ofMinutes(minutes), STEP, now);
    }

    private static LocalTimeWindow[] shift(String start, String end) {
        return new LocalTimeWindow[] {LocalTimeWindow.of(start, end)};
    }

    private static LocalTimeWindow[] none() {
        return new LocalTimeWindow[0];
    }

    private static List<TimeInterval> busy(String start, String end) {
        return List.of(new TimeInterval(at(MONDAY, start), at(MONDAY, end)));
    }

    private static Instant at(LocalDate date, String time) {
        return ZonedDateTime.of(date, LocalTime.parse(time), KOLKATA).toInstant();
    }
}
