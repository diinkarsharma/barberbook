package com.barberbook.hold;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the sweeper on a timer: once right after startup (to clean up anything that expired while the app
 * was down), then every barberbook.holds.sweep-interval (30 s) after the previous run finished.
 * Tests switch this off (barberbook.holds.sweeper.enabled=false) and call HoldSweeper.sweep() directly,
 * so a background run can never change rows in the middle of a test.
 */
@Component
@ConditionalOnProperty(name = "barberbook.holds.sweeper.enabled", havingValue = "true", matchIfMissing = true)
class HoldSweepSchedule {

    private final HoldSweeper sweeper;

    HoldSweepSchedule(HoldSweeper sweeper) {
        this.sweeper = sweeper;
    }

    @Scheduled(fixedDelayString = "${barberbook.holds.sweep-interval}")
    void run() {
        sweeper.sweep();
    }
}
