package com.barberbook.queue;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The wait-time formula with the worked example from the notes. Pure: no Spring, no database. */
class WaitEstimatorTest {

    private static final Instant NOW = Instant.parse("2030-01-14T05:00:00Z");
    private static final Duration HAIRCUT = Duration.ofMinutes(30);
    private static final Duration BEARD = Duration.ofMinutes(15);

    @Test
    void workedExampleTwoBarbersOneFreeNow() {
        // Arjun free in 10 min, Bala free now -> first chair opens in 0 min.
        List<Instant> freeAt = List.of(NOW.plus(Duration.ofMinutes(10)), NOW);

        List<Long> waits = WaitEstimator.estimateMinutes(NOW, freeAt, List.of(HAIRCUT, BEARD, HAIRCUT, HAIRCUT));

        // 0 + 0/2, 0 + 30/2, 0 + 45/2 = 22.5 -> 23, 0 + 75/2 = 37.5 -> 38
        assertThat(waits).containsExactly(0L, 15L, 23L, 38L);
    }

    @Test
    void bothBarbersBusyAddsTheTimeUntilTheFirstChairOpens() {
        List<Instant> freeAt = List.of(NOW.plus(Duration.ofMinutes(20)), NOW.plus(Duration.ofMinutes(12)));

        // 12 + 0/2 = 12, 12 + 30/2 = 27
        assertThat(WaitEstimator.estimateMinutes(NOW, freeAt, List.of(HAIRCUT, HAIRCUT))).containsExactly(12L, 27L);
    }

    @Test
    void oneBarberMeansEveryoneAheadAddsTheirFullTime() {
        assertThat(WaitEstimator.estimateMinutes(NOW, List.of(NOW), List.of(HAIRCUT, BEARD, HAIRCUT)))
                .containsExactly(0L, 30L, 45L);
    }

    @Test
    void barberRunningLateCountsAsFreeNowNotInThePast() {
        // The service "should" have ended 5 min ago: wait can't be negative.
        assertThat(WaitEstimator.estimateMinutes(NOW, List.of(NOW.minus(Duration.ofMinutes(5))), List.of(HAIRCUT)))
                .containsExactly(0L);
    }

    @Test
    void nobodyOnShiftMeansNoEstimate() {
        assertThat(WaitEstimator.estimateMinutes(NOW, List.of(), List.of(HAIRCUT, BEARD)))
                .containsExactly(null, null);
    }

    @Test
    void namesAreShortenedForThePublicScreen() {
        assertThat(QueueService.shortName("Ravi Kumar")).isEqualTo("Ravi K.");
        assertThat(QueueService.shortName("  Ravi   kumar singh ")).isEqualTo("Ravi S.");
        assertThat(QueueService.shortName("Sam")).isEqualTo("Sam");
    }
}
