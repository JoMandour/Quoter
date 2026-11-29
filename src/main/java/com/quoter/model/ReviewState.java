package com.quoter.model;

import java.time.LocalDate;
import java.util.Objects;

/**
 * Where a quote sits on the resurfacing ladder.
 *
 * @param step        number of times it has been kept in a row (0 = fresh)
 * @param dueOn       first day it may be shown again
 * @param lastShownOn last day it was today's quote, or {@code null}
 * @param kept        whether the latest decision was Keep
 * @param restCount   how many times it has been sent to rest
 */
public record ReviewState(int quoteId, int step, LocalDate dueOn, LocalDate lastShownOn, boolean kept, int restCount) {

    public ReviewState {
        Objects.requireNonNull(dueOn, "dueOn");
        if (step < 0) {
            throw new IllegalArgumentException("step must be >= 0");
        }
    }
}
