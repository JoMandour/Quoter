package com.quoter.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.quoter.dao.BackupDao;
import com.quoter.db.SchemaMigrator;
import com.quoter.model.DailyEntry;
import com.quoter.model.LibrarySnapshot;
import com.quoter.model.Quote;
import com.quoter.model.ReviewState;
import com.quoter.util.Json;

/**
 * JSON backup and restore. The file is plain, readable JSON so the user's
 * quotes and reflections are never locked inside the app.
 */
public final class BackupService {

    public static final String FORMAT = "quoter-backup";
    public static final int FORMAT_VERSION = 1;

    /** Thrown when a file is not a usable Quoter backup. */
    public static final class InvalidBackupException extends RuntimeException {
        public InvalidBackupException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    private final BackupDao dao;
    private final Clock clock;

    public BackupService(BackupDao dao, Clock clock) {
        this.dao = Objects.requireNonNull(dao, "dao");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    public void exportTo(Path file) throws IOException {
        String json = toJson(dao.snapshot());
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(temp, json, StandardCharsets.UTF_8);
        Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Reads and validates a backup without touching the database. */
    public LibrarySnapshot read(Path file) throws IOException {
        return fromJson(Files.readString(file, StandardCharsets.UTF_8));
    }

    public void restore(LibrarySnapshot snapshot) {
        dao.replaceAll(snapshot);
    }

    // ----- JSON mapping -----------------------------------------------------

    public String toJson(LibrarySnapshot snapshot) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", FORMAT);
        root.put("version", FORMAT_VERSION);
        root.put("schemaVersion", SchemaMigrator.LATEST_VERSION);
        root.put("exportedAt", Instant.now(clock).toString());

        List<Object> quotes = new ArrayList<>();
        for (Quote quote : snapshot.quotes()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", quote.id());
            item.put("quote", quote.quote());
            item.put("author", quote.author());
            item.put("book", quote.book());
            item.put("category", quote.category());
            item.put("createdAt", quote.createdAt() == null ? null : quote.createdAt().toString());
            quotes.add(item);
        }
        root.put("quotes", quotes);

        List<Object> states = new ArrayList<>();
        for (ReviewState state : snapshot.reviewStates()) {
            states.add(stateToMap(state));
        }
        root.put("reviewStates", states);

        List<Object> days = new ArrayList<>();
        for (DailyEntry entry : snapshot.dailyLog()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("day", entry.day().toString());
            item.put("quoteId", entry.quoteId());
            item.put("reflection", entry.reflection());
            item.put("outcome", entry.outcome() == null ? null : entry.outcome().name());
            item.put("prior", entry.priorState() == null ? null : stateToMap(entry.priorState()));
            item.put("updatedAt", entry.updatedAt().toString());
            days.add(item);
        }
        root.put("dailyLog", days);
        root.put("settings", new LinkedHashMap<>(new java.util.TreeMap<>(snapshot.settings())));
        return Json.write(root);
    }

    public LibrarySnapshot fromJson(String json) {
        try {
            Map<String, Object> root = asMap(Json.parse(json), "backup");
            if (!FORMAT.equals(root.get("format"))) {
                throw new IllegalArgumentException("This file is not a Quoter backup.");
            }
            long version = asLong(root.get("version"), "version");
            if (version > FORMAT_VERSION) {
                throw new IllegalArgumentException("This backup was made by a newer version of Quoter.");
            }

            List<Quote> quotes = new ArrayList<>();
            Set<Integer> ids = new HashSet<>();
            for (Object raw : asList(root.get("quotes"), "quotes")) {
                Map<String, Object> item = asMap(raw, "quote");
                int id = (int) asLong(item.get("id"), "quote id");
                if (!ids.add(id)) {
                    throw new IllegalArgumentException("Duplicate quote id " + id);
                }
                String createdAt = (String) item.get("createdAt");
                quotes.add(new Quote(id, asString(item.get("book"), "book"), asString(item.get("quote"), "quote"),
                        asString(item.get("author"), "author"), asString(item.get("category"), "category"),
                        createdAt == null ? null : Instant.parse(createdAt)));
            }

            List<ReviewState> states = new ArrayList<>();
            for (Object raw : asList(root.getOrDefault("reviewStates", List.of()), "reviewStates")) {
                ReviewState state = stateFromMap(asMap(raw, "review state"), null);
                if (ids.contains(state.quoteId())) {
                    states.add(state);
                }
            }

            List<DailyEntry> days = new ArrayList<>();
            for (Object raw : asList(root.getOrDefault("dailyLog", List.of()), "dailyLog")) {
                Map<String, Object> item = asMap(raw, "daily entry");
                Object rawQuoteId = item.get("quoteId");
                Integer quoteId = rawQuoteId == null ? null : (int) asLong(rawQuoteId, "quoteId");
                if (quoteId != null && !ids.contains(quoteId)) {
                    quoteId = null;
                }
                Object rawPrior = item.get("prior");
                ReviewState prior = rawPrior == null || quoteId == null
                        ? null : stateFromMap(asMap(rawPrior, "prior"), quoteId);
                String outcome = (String) item.get("outcome");
                days.add(new DailyEntry(LocalDate.parse(asString(item.get("day"), "day")), quoteId,
                        (String) item.get("reflection"),
                        outcome == null ? null : DailyEntry.Outcome.valueOf(outcome),
                        prior, Instant.parse(asString(item.get("updatedAt"), "updatedAt"))));
            }

            Map<String, String> settings = new LinkedHashMap<>();
            for (Map.Entry<String, Object> entry : asMap(root.getOrDefault("settings", Map.of()), "settings").entrySet()) {
                settings.put(entry.getKey(), String.valueOf(entry.getValue()));
            }
            return new LibrarySnapshot(quotes, states, days, settings);
        } catch (RuntimeException e) {
            throw new InvalidBackupException("Could not read the backup: " + e.getMessage(), e);
        }
    }

    private static Map<String, Object> stateToMap(ReviewState state) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("quoteId", state.quoteId());
        item.put("step", state.step());
        item.put("dueOn", state.dueOn().toString());
        item.put("lastShownOn", state.lastShownOn() == null ? null : state.lastShownOn().toString());
        item.put("kept", state.kept());
        item.put("restCount", state.restCount());
        return item;
    }

    private static ReviewState stateFromMap(Map<String, Object> item, Integer quoteIdOverride) {
        String lastShown = (String) item.get("lastShownOn");
        int quoteId = quoteIdOverride != null ? quoteIdOverride : (int) asLong(item.get("quoteId"), "quoteId");
        return new ReviewState(quoteId,
                (int) asLong(item.get("step"), "step"),
                LocalDate.parse(asString(item.get("dueOn"), "dueOn")),
                lastShown == null ? null : LocalDate.parse(lastShown),
                Boolean.TRUE.equals(item.get("kept")),
                (int) asLong(item.getOrDefault("restCount", 0L), "restCount"));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object value, String what) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        throw new IllegalArgumentException("Expected an object for " + what);
    }

    private static List<?> asList(Object value, String what) {
        if (value instanceof List<?> list) {
            return list;
        }
        throw new IllegalArgumentException("Expected a list for " + what);
    }

    private static long asLong(Object value, String what) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        throw new IllegalArgumentException("Expected a number for " + what);
    }

    private static String asString(Object value, String what) {
        if (value instanceof String text) {
            return text;
        }
        throw new IllegalArgumentException("Expected text for " + what);
    }
}
