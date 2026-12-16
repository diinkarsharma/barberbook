package com.barberbook.slot;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The two building blocks on their own, with minutes after 10:00 UTC for easy reading. */
class IntervalMathTest {

    @Test
    void mergeJoinsOverlappingAndTouchingAndSorts() {
        List<TimeInterval> merged = IntervalMath.merge(List.of(
                iv(60, 90),     // 11:00-11:30
                iv(0, 30),      // 10:00-10:30
                iv(30, 45),     // touches the previous one
                iv(40, 50),     // inside the previous one
                iv(120, 130)));

        assertThat(merged).containsExactly(iv(0, 50), iv(60, 90), iv(120, 130));
    }

    @Test
    void mergeOfNothingIsNothing() {
        assertThat(IntervalMath.merge(List.of())).isEmpty();
    }

    @Test
    void subtractCutsHolesOutOfWindows() {
        List<TimeInterval> free = IntervalMath.subtract(
                List.of(iv(0, 120)),
                List.of(iv(30, 45), iv(60, 90)));

        assertThat(free).containsExactly(iv(0, 30), iv(45, 60), iv(90, 120));
    }

    @Test
    void subtractHandlesBusyAtTheEdgesAndAcrossWindows() {
        List<TimeInterval> free = IntervalMath.subtract(
                List.of(iv(0, 60), iv(100, 160)),
                List.of(iv(-30, 10), iv(50, 110), iv(150, 200)));

        // The 50-110 block eats the end of window 1 AND the start of window 2.
        assertThat(free).containsExactly(iv(10, 50), iv(110, 150));
    }

    @Test
    void subtractWhenBusyCoversEverything() {
        assertThat(IntervalMath.subtract(List.of(iv(0, 60)), List.of(iv(-10, 70)))).isEmpty();
    }

    @Test
    void overlapsAndContains() {
        assertThat(iv(0, 30).overlaps(iv(15, 45))).isTrue();
        assertThat(iv(0, 30).overlaps(iv(30, 60))).isFalse();   // touching
        assertThat(iv(0, 60).contains(iv(10, 20))).isTrue();
        assertThat(iv(0, 60).contains(iv(50, 70))).isFalse();
    }

    private static TimeInterval iv(int fromMinute, int toMinute) {
        Instant base = Instant.parse("2030-01-14T10:00:00Z");
        return new TimeInterval(base.plusSeconds(fromMinute * 60L), base.plusSeconds(toMinute * 60L));
    }
}
