package com.quoter.service;

import java.time.LocalDate;

import com.quoter.model.ReviewState;

/**
 * The resurfacing ladder. Pure functions only: given the state before today
 * and today's date, return the state after.
 *
 * <ul>
 *   <li><b>Shown, no decision</b>: comes back in {@value #UNDECIDED_DAYS} days.</li>
 *   <li><b>Keep</b>: climbs one rung; each rung waits longer (3, 7, 14, 30, 60, 120, then 240 days).</li>
 *   <li><b>Rest</b>: drops back to the bottom rung and sleeps for {@value #REST_DAYS} days.</li>
 * </ul>
 *
 * The ladder is deliberately invisible in the UI: the user only ever sees
 * "it will come back".
 */
public final class Ladder {

    static final int[] KEEP_INTERVAL_DAYS = {3, 7, 14, 30, 60, 120, 240};
    public static final int UNDECIDED_DAYS = 7;
    public static final int REST_DAYS = 60;

    private Ladder() {
    }

    /** Days until a quote kept from {@code step} comes back. */
    public static int intervalAfterKeep(int step) {
        return KEEP_INTERVAL_DAYS[Math.min(Math.max(step, 0), KEEP_INTERVAL_DAYS.length - 1)];
    }

    /** The quote became today's quote; nothing decided yet. */
    public static ReviewState onShown(int quoteId, ReviewState prior, LocalDate today) {
        int step = prior == null ? 0 : prior.step();
        boolean kept = prior != null && prior.kept();
        int restCount = prior == null ? 0 : prior.restCount();
        return new ReviewState(quoteId, step, today.plusDays(UNDECIDED_DAYS), today, kept, restCount);
    }

    public static ReviewState keep(int quoteId, ReviewState prior, LocalDate today) {
        int step = prior == null ? 0 : prior.step();
        int restCount = prior == null ? 0 : prior.restCount();
        return new ReviewState(quoteId, step + 1, today.plusDays(intervalAfterKeep(step)), today, true, restCount);
    }

    public static ReviewState rest(int quoteId, ReviewState prior, LocalDate today) {
        int restCount = prior == null ? 0 : prior.restCount();
        return new ReviewState(quoteId, 0, today.plusDays(REST_DAYS), today, false, restCount + 1);
    }
}
