package com.quoter.model;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;

/**
 * One row per day the user came back: which quote was today's, the private
 * reflection written about it, and the Keep/Rest decision.
 *
 * @param quoteId    today's quote, or {@code null} if it was later deleted
 * @param outcome    {@code null} until the user decides
 * @param priorState review state as it was before today's pick, or
 *                   {@code null} if the quote had never been shown. Decisions
 *                   are always computed from this snapshot, so changing your
 *                   mind on the same day is safe.
 */
public record DailyEntry(LocalDate day, Integer quoteId, String reflection, Outcome outcome,
                         ReviewState priorState, Instant updatedAt) {

    public enum Outcome {
        KEPT,
        RESTED
    }

    public DailyEntry {
        Objects.requireNonNull(day, "day");
        reflection = reflection == null ? "" : reflection;
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    public boolean hasReflection() {
        return !reflection.isBlank();
    }
}
