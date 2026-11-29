package com.quoter.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.quoter.dao.BackupDao;
import com.quoter.dao.DailyLogDao;
import com.quoter.dao.QuoteDao;
import com.quoter.dao.ReviewDao;
import com.quoter.dao.SettingsDao;
import com.quoter.db.Database;
import com.quoter.db.SchemaMigrator;
import com.quoter.model.LibrarySnapshot;
import com.quoter.model.Quote;
import com.quoter.service.BackupService.InvalidBackupException;
import com.quoter.util.Json;

class BackupAndExportTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-29T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void jsonRoundTripsNestedStructuresAndUnicode() {
        Map<String, Object> input = Map.of(
                "quote", "\u201CHello\u201D \n\t \\ world",
                "count", 42L,
                "ratio", 1.25,
                "active", true,
                "items", List.of("a", "b"));

        String encoded = Json.write(input);
        Object decoded = Json.parse(encoded);

        assertEquals(input, decoded);
        assertThrows(Json.ParseException.class, () -> Json.parse("{broken"));
    }

    @Test
    void backupServiceRoundTripsFullLibraryAndRestoresCleanly() throws Exception {
        Database sourceDb = new Database(tempDir.resolve("source.db"));
        new SchemaMigrator(sourceDb, FIXED_CLOCK).migrate();
        QuoteDao sourceQuotes = new QuoteDao(sourceDb, FIXED_CLOCK);
        ReviewDao sourceReviews = new ReviewDao(sourceDb);
        DailyLogDao sourceLog = new DailyLogDao(sourceDb);
        SettingsDao sourceSettings = new SettingsDao(sourceDb);

        Quote q1 = sourceQuotes.insert(new Quote("Meditations", "Be like the headland.", "Marcus Aurelius", "Stoicism"));
        ReviewService reviewService = new ReviewService(sourceQuotes, sourceReviews, sourceLog, FIXED_CLOCK);
        reviewService.todaysQuote();
        reviewService.saveReflection("Calm under pressure.");
        reviewService.keep();

        AppSettings appSettings = new AppSettings(sourceSettings);
        appSettings.rememberCardStyle("midnight", "EDITORIAL", "SQUARE", 2);
        appSettings.setReminderEnabled(true);
        appSettings.setReminderTime(LocalTime.of(8, 30));

        BackupService sourceBackup = new BackupService(
                new BackupDao(sourceDb, sourceQuotes, sourceReviews, sourceLog, sourceSettings), FIXED_CLOCK);
        Path backupFile = tempDir.resolve("quoter-backup.json");
        sourceBackup.exportTo(backupFile);
        assertTrue(Files.exists(backupFile));

        // Restore into a completely separate database.
        Database targetDb = new Database(tempDir.resolve("target.db"));
        new SchemaMigrator(targetDb, FIXED_CLOCK).migrate();
        QuoteDao targetQuotes = new QuoteDao(targetDb, FIXED_CLOCK);
        ReviewDao targetReviews = new ReviewDao(targetDb);
        DailyLogDao targetLog = new DailyLogDao(targetDb);
        SettingsDao targetSettings = new SettingsDao(targetDb);
        BackupService targetBackup = new BackupService(
                new BackupDao(targetDb, targetQuotes, targetReviews, targetLog, targetSettings), FIXED_CLOCK);

        LibrarySnapshot snapshot = targetBackup.read(backupFile);
        targetBackup.restore(snapshot);

        assertEquals(1, targetQuotes.count());
        assertEquals(q1.quote(), targetQuotes.findById(q1.id()).orElseThrow().quote());
        assertEquals(1, targetReviews.findAll().size());
        assertEquals(1, targetLog.findAll().size());
        assertEquals("Calm under pressure.", targetLog.findAll().getFirst().reflection());
        AppSettings restoredSettings = new AppSettings(targetSettings);
        assertEquals("midnight", restoredSettings.cardPreset().orElseThrow());
        assertEquals(2, restoredSettings.cardScale());
        assertTrue(restoredSettings.reminderEnabled());
        assertEquals(LocalTime.of(8, 30), restoredSettings.reminderTime());
    }

    @Test
    void invalidBackupIsRejectedWithoutTouchingExistingData() throws Exception {
        Database db = new Database(tempDir.resolve("safe.db"));
        new SchemaMigrator(db, FIXED_CLOCK).migrate();
        QuoteDao quotes = new QuoteDao(db, FIXED_CLOCK);
        quotes.insert(new Quote("Book", "Keep me safe.", "Author", "General"));

        BackupService backupService = new BackupService(
                new BackupDao(db, quotes, new ReviewDao(db), new DailyLogDao(db), new SettingsDao(db)), FIXED_CLOCK);
        Path badFile = tempDir.resolve("bad.json");
        Files.writeString(badFile, "{\"format\":\"wrong\",\"version\":1}");

        assertThrows(InvalidBackupException.class, () -> backupService.read(badFile));
        assertEquals(1, quotes.count());
    }

    @Test
    void markdownExporterGroupsByCategoryAndIncludesReflections() {
        Database db = new Database(tempDir.resolve("md.db"));
        new SchemaMigrator(db, FIXED_CLOCK).migrate();
        QuoteDao quotes = new QuoteDao(db, FIXED_CLOCK);
        ReviewDao reviews = new ReviewDao(db);
        DailyLogDao log = new DailyLogDao(db);

        quotes.insert(new Quote("Dune", "Fear is the mind-killer.", "Frank Herbert", "Sci-Fi"));
        ReviewService reviewService = new ReviewService(quotes, reviews, log, FIXED_CLOCK);
        reviewService.todaysQuote();
        reviewService.saveReflection("Read before hard conversations.");

        String markdown = MarkdownExporter.render(quotes.getAll(), log.findAll(), LocalDate.of(2026, 11, 29));

        assertTrue(markdown.contains("# Quoter"));
        assertTrue(markdown.contains("## Sci-Fi"));
        assertTrue(markdown.contains("> Fear is the mind-killer."));
        assertTrue(markdown.contains("Frank Herbert, *Dune*"));
        assertTrue(markdown.contains("Read before hard conversations."));
    }

    @Test
    void reminderScheduleCalculatesNextOccurrenceAndSkipsVisitedDays() {
        ZonedDateTime morning = ZonedDateTime.of(2026, 11, 29, 8, 30, 0, 0, ZoneOffset.UTC);
        assertEquals(Duration.ofMinutes(30), ReminderSchedule.delayUntilNext(LocalTime.of(9, 0), morning));

        ZonedDateTime evening = ZonedDateTime.of(2026, 11, 29, 21, 0, 0, 0, ZoneOffset.UTC);
        assertEquals(Duration.ofHours(12), ReminderSchedule.delayUntilNext(LocalTime.of(9, 0), evening));

        assertTrue(ReminderSchedule.shouldRemind(false));
        assertFalse(ReminderSchedule.shouldRemind(true));
    }
}
