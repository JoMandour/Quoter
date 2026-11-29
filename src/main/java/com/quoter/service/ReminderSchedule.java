package com.quoter.service;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZonedDateTime;

/** When the next daily reminder should fire. Pure, so it is easy to test. */
public final class ReminderSchedule {

    private ReminderSchedule() {
    }

    /** Time until the next occurrence of {@code at}, strictly after {@code now}. */
    public static Duration delayUntilNext(LocalTime at, ZonedDateTime now) {
        ZonedDateTime next = now.with(at.withSecond(0).withNano(0));
        if (!next.isAfter(now)) {
            next = now.plusDays(1).with(at.withSecond(0).withNano(0));
        }
        return Duration.between(now, next);
    }

    /** Only nudge if the user has not come back today: the reminder is a door, not a nag. */
    public static boolean shouldRemind(boolean visitedToday) {
        return !visitedToday;
    }
}
