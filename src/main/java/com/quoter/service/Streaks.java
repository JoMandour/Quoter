package com.quoter.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

/** Counts consecutive days of returning. */
public final class Streaks {

    private Streaks() {
    }

    /**
     * Consecutive visited days ending today. If today has not been visited yet
     * the streak is still alive and is counted up to yesterday, so opening the
     * app late in the day never shows a "broken" streak.
     */
    public static int current(Collection<LocalDate> visitedDays, LocalDate today) {
        Set<LocalDate> days = new HashSet<>(visitedDays);
        LocalDate cursor = days.contains(today) ? today : today.minusDays(1);
        int count = 0;
        while (days.contains(cursor)) {
            count++;
            cursor = cursor.minusDays(1);
        }
        return count;
    }
}
