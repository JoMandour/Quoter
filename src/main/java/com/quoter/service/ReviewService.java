package com.quoter.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.quoter.dao.DailyLogDao;
import com.quoter.dao.QuoteDao;
import com.quoter.dao.ReviewDao;
import com.quoter.model.DailyEntry;
import com.quoter.model.DailyEntry.Outcome;
import com.quoter.model.Quote;
import com.quoter.model.ReviewState;

/**
 * The daily ritual: one quote per day, a private reflection, and a Keep/Rest
 * decision that schedules when it comes back. All time comes from the injected
 * {@link Clock}, so the behaviour is fully testable without a UI.
 */
public final class ReviewService {

    /** Today's quote together with today's log entry. */
    public record Today(Quote quote, DailyEntry entry) {
    }

    private final QuoteDao quotes;
    private final ReviewDao reviews;
    private final DailyLogDao log;
    private final Clock clock;

    public ReviewService(QuoteDao quotes, ReviewDao reviews, DailyLogDao log, Clock clock) {
        this.quotes = Objects.requireNonNull(quotes, "quotes");
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.log = Objects.requireNonNull(log, "log");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /**
     * Returns today's quote, choosing and persisting it on the first call of
     * the day. Empty only when the library has no quotes.
     */
    public Optional<Today> todaysQuote() {
        LocalDate day = today();
        Optional<DailyEntry> existing = log.find(day);
        if (existing.isPresent() && existing.get().quoteId() != null) {
            Optional<Quote> quote = quotes.findById(existing.get().quoteId());
            if (quote.isPresent()) {
                return Optional.of(new Today(quote.get(), existing.get()));
            }
        }
        return pick(day);
    }

    private Optional<Today> pick(LocalDate day) {
        List<Quote> all = quotes.getAll();
        if (all.isEmpty()) {
            return Optional.empty();
        }
        Map<Integer, ReviewState> states = reviews.findAll().stream()
                .collect(Collectors.toMap(ReviewState::quoteId, Function.identity()));
        Optional<DailyEntry> yesterday = log.find(day.minusDays(1));
        Integer avoid = yesterday.map(DailyEntry::quoteId).orElse(null);
        boolean preferFresh = yesterday.map(entry -> entry.priorState() != null).orElse(false);

        List<TodayPicker.Candidate> candidates = all.stream()
                .map(quote -> {
                    ReviewState state = states.get(quote.id());
                    return new TodayPicker.Candidate(quote.id(),
                            state == null ? null : state.dueOn(),
                            state == null ? null : state.lastShownOn(),
                            quote.createdAt());
                })
                .toList();

        int chosenId = TodayPicker.choose(candidates, day, avoid, preferFresh).orElseThrow();
        Quote chosen = all.stream().filter(quote -> quote.id() == chosenId).findFirst().orElseThrow();
        ReviewState prior = states.get(chosenId);

        DailyEntry entry = new DailyEntry(day, chosenId, "", null, prior, now());
        log.recordPick(entry, Ladder.onShown(chosenId, prior, day));
        return Optional.of(new Today(chosen, entry));
    }

    public Today keep() {
        return decide(Outcome.KEPT);
    }

    public Today rest() {
        return decide(Outcome.RESTED);
    }

    /** Takes back today's decision; the quote goes back to "shown, undecided". */
    public Today clearDecision() {
        return decide(null);
    }

    private Today decide(Outcome outcome) {
        Today today = todaysQuote().orElseThrow(() -> new IllegalStateException("There is no quote today."));
        DailyEntry entry = today.entry();
        if (entry.outcome() == outcome) {
            return today;
        }
        int quoteId = today.quote().id();
        ReviewState prior = entry.priorState();
        LocalDate day = entry.day();
        ReviewState next = switch (outcome) {
            case KEPT -> Ladder.keep(quoteId, prior, day);
            case RESTED -> Ladder.rest(quoteId, prior, day);
            case null -> Ladder.onShown(quoteId, prior, day);
        };
        DailyEntry updated = new DailyEntry(day, quoteId, entry.reflection(), outcome, prior, now());
        log.recordDecision(updated, next);
        return new Today(today.quote(), updated);
    }

    /** Autosave target for the reflection box. Ignored if there is no quote today. */
    public void saveReflection(String text) {
        String value = text == null ? "" : text;
        log.find(today())
                .filter(entry -> entry.quoteId() != null)
                .filter(entry -> !entry.reflection().equals(value))
                .ifPresent(entry -> log.save(new DailyEntry(entry.day(), entry.quoteId(), value,
                        entry.outcome(), entry.priorState(), now())));
    }

    /** The most recent reflection on this quote written before today. */
    public Optional<DailyEntry> previousReflection(int quoteId) {
        LocalDate day = today();
        return log.findByQuote(quoteId).stream()
                .filter(DailyEntry::hasReflection)
                .filter(entry -> entry.day().isBefore(day))
                .max(Comparator.comparing(DailyEntry::day));
    }

    public int currentStreak() {
        return Streaks.current(log.visitedDays(), today());
    }

    public boolean hasVisitedToday() {
        return log.find(today()).isPresent();
    }

    public Optional<ReviewState> stateOf(int quoteId) {
        return reviews.find(quoteId);
    }

    private Instant now() {
        return Instant.now(clock);
    }
}
