package com.quoter.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Chooses today's quote. Pure and deterministic: the same inputs always give
 * the same answer, and the answer is persisted, so today's quote never changes
 * on restart.
 */
public final class TodayPicker {

    /**
     * @param dueOn       {@code null} if the quote has never been shown
     * @param lastShownOn {@code null} if the quote has never been shown
     */
    public record Candidate(int quoteId, LocalDate dueOn, LocalDate lastShownOn, Instant createdAt) {

        boolean isFresh() {
            return dueOn == null;
        }

        boolean isDue(LocalDate today) {
            return dueOn != null && !dueOn.isAfter(today);
        }
    }

    private static final Comparator<Candidate> DUE_ORDER = Comparator
            .comparing(Candidate::dueOn)
            .thenComparing(Candidate::lastShownOn, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparingInt(Candidate::quoteId);

    private static final Comparator<Candidate> FRESH_ORDER = Comparator
            .comparing(Candidate::createdAt, Comparator.nullsFirst(Comparator.naturalOrder()))
            .thenComparingInt(Candidate::quoteId);

    private TodayPicker() {
    }

    /**
     * @param avoidQuoteId yesterday's quote, skipped unless it is the only one
     * @param preferFresh  true when yesterday resurfaced an old quote; new
     *                     quotes then go first so they are never starved by a
     *                     growing review pile
     */
    public static Optional<Integer> choose(List<Candidate> candidates, LocalDate today,
                                           Integer avoidQuoteId, boolean preferFresh) {
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        List<Candidate> withoutYesterday = candidates.stream()
                .filter(candidate -> avoidQuoteId == null || candidate.quoteId() != avoidQuoteId)
                .toList();
        List<Candidate> pool = withoutYesterday.isEmpty() ? candidates : withoutYesterday;

        Optional<Candidate> due = pool.stream().filter(c -> c.isDue(today)).min(DUE_ORDER);
        Optional<Candidate> fresh = pool.stream().filter(Candidate::isFresh).min(FRESH_ORDER);

        Optional<Candidate> chosen = preferFresh ? fresh.or(() -> due) : due.or(() -> fresh);
        // Nothing due and nothing new: show whatever comes back soonest.
        return chosen.or(() -> pool.stream().filter(c -> !c.isFresh()).min(DUE_ORDER))
                .map(Candidate::quoteId);
    }
}
