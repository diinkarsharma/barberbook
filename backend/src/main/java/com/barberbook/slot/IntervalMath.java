package com.barberbook.slot;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;

/** The two classic interval operations the slot engine needs: merge and subtract. */
public final class IntervalMath {

    private IntervalMath() {
    }

    /**
     * Sorts by start and joins intervals that overlap or touch into one.
     * [10:00,10:30) + [10:30,11:00) + [10:45,11:15) -> [10:00,11:15).
     * Time: O(n log n) for the sort, then one O(n) pass.
     */
    public static List<TimeInterval> merge(Collection<TimeInterval> intervals) {
        List<TimeInterval> sorted = new ArrayList<>(intervals);
        sorted.sort(Comparator.comparing(TimeInterval::start));

        List<TimeInterval> merged = new ArrayList<>();
        for (TimeInterval next : sorted) {
            if (!merged.isEmpty()) {
                TimeInterval last = merged.getLast();
                if (!next.start().isAfter(last.end())) {          // overlaps or touches the last one
                    if (next.end().isAfter(last.end())) {
                        merged.set(merged.size() - 1, new TimeInterval(last.start(), next.end()));
                    }
                    continue;
                }
            }
            merged.add(next);
        }
        return merged;
    }

    /**
     * Free time = windows minus busy. Both lists must be sorted and merged (output of {@link #merge}).
     * One pointer walks the busy list across ALL windows and never moves backwards,
     * so the whole sweep is O(windows + busy).
     */
    public static List<TimeInterval> subtract(List<TimeInterval> windows, List<TimeInterval> busy) {
        List<TimeInterval> free = new ArrayList<>();
        int b = 0;
        for (TimeInterval window : windows) {
            // Skip busy blocks that end before this window starts; later windows start even later.
            while (b < busy.size() && !busy.get(b).end().isAfter(window.start())) {
                b++;
            }
            Instant cursor = window.start();
            int i = b;
            while (i < busy.size() && busy.get(i).start().isBefore(window.end())) {
                TimeInterval block = busy.get(i);
                if (block.start().isAfter(cursor)) {
                    free.add(new TimeInterval(cursor, block.start()));
                }
                if (block.end().isAfter(cursor)) {
                    cursor = block.end();
                }
                if (!cursor.isBefore(window.end())) {
                    break;
                }
                i++;
            }
            if (cursor.isBefore(window.end())) {
                free.add(new TimeInterval(cursor, window.end()));
            }
        }
        return free;
    }
}
