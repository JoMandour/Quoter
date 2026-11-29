package com.quoter.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.quoter.dao.DailyLogDao;
import com.quoter.dao.QuoteDao;
import com.quoter.dao.ReviewDao;
import com.quoter.db.Database;
import com.quoter.db.SchemaMigrator;
import com.quoter.model.DailyEntry;
import com.quoter.model.DailyEntry.Outcome;
import com.quoter.model.Quote;
import com.quoter.model.ReviewState;
import com.quoter.service.ReviewService.Today;

class ReviewServiceTest {

    private static final class MutableClock extends Clock {
        private Instant instant;
        private final ZoneId zone;

        MutableClock(Instant initial, ZoneId zone) {
            this.instant = initial;
            this.zone = zone;
        }

        void advanceDays(long days) {
            instant = instant.plus(Duration.ofDays(days));
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MutableClock(instant, zone);
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    @TempDir
    Path tempDir;

    private Database database;
    private MutableClock clock;
    private QuoteDao quoteDao;
    private ReviewDao reviewDao;
    private DailyLogDao logDao;
    private ReviewService service;

    @BeforeEach
    void setUp() {
        database = new Database(tempDir.resolve("review.db"));
        clock = new MutableClock(Instant.parse("2026-11-01T08:00:00Z"), ZoneOffset.UTC);
        new SchemaMigrator(database, clock).migrate();
        quoteDao = new QuoteDao(database, clock);
        reviewDao = new ReviewDao(database);
        logDao = new DailyLogDao(database);
        service = new ReviewService(quoteDao, reviewDao, logDao, clock);
    }

    @Test
    void emptyLibraryReturnsEmptyWithoutSilentSeeding() {
        assertTrue(service.todaysQuote().isEmpty());
        assertEquals(0, quoteDao.count());
        assertEquals(0, service.currentStreak());
    }

    @Test
    void starterQuotesLoadExplicitlyAndDoNotDuplicate() {
        int added = StarterQuotes.addMissing(quoteDao);
        assertEquals(18, added);
        assertEquals(18, quoteDao.count());

        assertEquals(0, StarterQuotes.addMissing(quoteDao));
        assertEquals(18, quoteDao.count());
    }

    @Test
    void todaysQuoteIsStableAcrossRestarts() {
        quoteDao.insert(new Quote("Book A", "Quote one.", "Author A", "General"));
        quoteDao.insert(new Quote("Book B", "Quote two.", "Author B", "General"));

        Today firstOpen = service.todaysQuote().orElseThrow();

        // Simulate restarting the application on the same day.
        ReviewService restarted = new ReviewService(quoteDao, reviewDao, logDao, clock);
        Today secondOpen = restarted.todaysQuote().orElseThrow();

        assertEquals(firstOpen.quote().id(), secondOpen.quote().id());
        assertEquals(firstOpen.entry().day(), secondOpen.entry().day());
    }

    @Test
    void keepLadderAdvancesThroughExpectedIntervals() {
        Quote only = quoteDao.insert(new Quote("Book", "Hold fast.", "Author", "Essays"));
        int[] expectedDays = {3, 7, 14, 30, 60, 120, 240, 240};

        for (int rung = 0; rung < expectedDays.length; rung++) {
            LocalDate day = service.today();
            Today today = service.todaysQuote().orElseThrow();
            assertEquals(only.id(), today.quote().id());

            service.keep();
            ReviewState state = service.stateOf(only.id()).orElseThrow();
            assertEquals(rung + 1, state.step());
            assertTrue(state.kept());
            assertEquals(day.plusDays(expectedDays[rung]), state.dueOn());

            clock.advanceDays(expectedDays[rung]);
        }
    }

    @Test
    void restResetsStepToZeroAndSchedulesSixtyDaysOut() {
        Quote only = quoteDao.insert(new Quote("Book", "Let it rest.", "Author", "Essays"));

        service.todaysQuote();
        service.keep();
        clock.advanceDays(3);

        service.todaysQuote();
        service.keep();
        assertEquals(2, service.stateOf(only.id()).orElseThrow().step());

        clock.advanceDays(7);
        LocalDate restDay = service.today();
        service.todaysQuote();
        service.rest();

        ReviewState rested = service.stateOf(only.id()).orElseThrow();
        assertEquals(0, rested.step());
        assertFalse(rested.kept());
        assertEquals(1, rested.restCount());
        assertEquals(restDay.plusDays(Ladder.REST_DAYS), rested.dueOn());
    }

    @Test
    void undecidedQuoteReschedulesSevenDaysOut() {
        Quote only = quoteDao.insert(new Quote("Book", "Undecided.", "Author", "Essays"));
        LocalDate day = service.today();

        Today today = service.todaysQuote().orElseThrow();
        assertNull(today.entry().outcome());

        ReviewState state = service.stateOf(only.id()).orElseThrow();
        assertEquals(0, state.step());
        assertEquals(day.plusDays(Ladder.UNDECIDED_DAYS), state.dueOn());
    }

    @Test
    void changingDecisionOnSameDayUsesPriorStateWithoutCompoundingSteps() {
        Quote only = quoteDao.insert(new Quote("Book", "Change mind.", "Author", "Essays"));
        LocalDate day = service.today();

        service.todaysQuote();
        Today kept = service.keep();
        assertEquals(Outcome.KEPT, kept.entry().outcome());
        assertEquals(1, service.stateOf(only.id()).orElseThrow().step());

        Today rested = service.rest();
        assertEquals(Outcome.RESTED, rested.entry().outcome());
        assertEquals(0, service.stateOf(only.id()).orElseThrow().step());
        assertEquals(1, service.stateOf(only.id()).orElseThrow().restCount());

        Today cleared = service.clearDecision();
        assertNull(cleared.entry().outcome());
        assertEquals(day.plusDays(Ladder.UNDECIDED_DAYS), service.stateOf(only.id()).orElseThrow().dueOn());

        service.keep();
        ReviewState finalState = service.stateOf(only.id()).orElseThrow();
        assertEquals(1, finalState.step());
        assertEquals(0, finalState.restCount());
        assertEquals(day.plusDays(3), finalState.dueOn());
    }

    @Test
    void alternatesFreshQuotesWithResurfacedQuotesAndAvoidsYesterday() {
        Quote q1 = quoteDao.insert(new Quote("Book 1", "First.", "A", "Cat"));
        Quote q2 = quoteDao.insert(new Quote("Book 2", "Second.", "B", "Cat"));
        Quote q3 = quoteDao.insert(new Quote("Book 3", "Third.", "C", "Cat"));

        Today day1 = service.todaysQuote().orElseThrow();
        assertEquals(q1.id(), day1.quote().id());
        service.keep(); // due in 3 days (day 4)

        clock.advanceDays(1);
        Today day2 = service.todaysQuote().orElseThrow();
        assertEquals(q2.id(), day2.quote().id());
        assertNotEquals(day1.quote().id(), day2.quote().id());

        clock.advanceDays(2); // day 4: q1 is due, q3 is still fresh
        Today day4 = service.todaysQuote().orElseThrow();
        assertEquals(q1.id(), day4.quote().id()); // resurfaced due quote

        clock.advanceDays(1); // day 5: yesterday was resurfaced, so prefer fresh q3
        Today day5 = service.todaysQuote().orElseThrow();
        assertEquals(q3.id(), day5.quote().id());
    }

    @Test
    void streakTracksConsecutiveDaysAndSurvivesBeforeTodaysVisit() {
        quoteDao.insert(new Quote("Book", "Streak quote.", "Author", "Essays"));

        assertEquals(0, service.currentStreak());
        service.todaysQuote();
        assertEquals(1, service.currentStreak());

        clock.advanceDays(1);
        // Before opening Today on day 2, streak from yesterday is still 1.
        assertEquals(1, service.currentStreak());
        assertFalse(service.hasVisitedToday());

        service.todaysQuote();
        assertTrue(service.hasVisitedToday());
        assertEquals(2, service.currentStreak());

        clock.advanceDays(2); // skipped a day
        assertEquals(0, service.currentStreak());
        service.todaysQuote();
        assertEquals(1, service.currentStreak());
    }

    @Test
    void savesReflectionAndSurfacesEarlierNoteWhenQuoteReturns() {
        Quote only = quoteDao.insert(new Quote("Book", "Echoes.", "Author", "Essays"));
        LocalDate day1 = service.today();

        service.todaysQuote();
        service.saveReflection("First reading stirred a memory.");
        service.keep();

        assertEquals("First reading stirred a memory.", service.todaysQuote().orElseThrow().entry().reflection());
        assertTrue(service.previousReflection(only.id()).isEmpty()); // today's note is not "earlier"

        clock.advanceDays(3);
        service.todaysQuote();
        Optional<DailyEntry> prior = service.previousReflection(only.id());
        assertTrue(prior.isPresent());
        assertEquals(day1, prior.get().day());
        assertEquals("First reading stirred a memory.", prior.get().reflection());
    }

    @Test
    void deletingTodaysQuoteAllowsPickingReplacement() {
        Quote q1 = quoteDao.insert(new Quote("Book 1", "First.", "A", "Cat"));
        Quote q2 = quoteDao.insert(new Quote("Book 2", "Second.", "B", "Cat"));

        Today first = service.todaysQuote().orElseThrow();
        assertEquals(q1.id(), first.quote().id());

        assertTrue(quoteDao.delete(q1.id()));
        Today replacement = service.todaysQuote().orElseThrow();
        assertEquals(q2.id(), replacement.quote().id());
    }
}
