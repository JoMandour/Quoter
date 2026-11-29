package com.quoter.dao;

import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

import com.quoter.db.Database;
import com.quoter.model.DailyEntry;
import com.quoter.model.LibrarySnapshot;
import com.quoter.model.Quote;
import com.quoter.model.ReviewState;

/** Reads and replaces the whole library at once, for backup and restore. */
public final class BackupDao {

    private final Database database;
    private final QuoteDao quotes;
    private final ReviewDao reviews;
    private final DailyLogDao log;
    private final SettingsDao settings;

    public BackupDao(Database database, QuoteDao quotes, ReviewDao reviews, DailyLogDao log, SettingsDao settings) {
        this.database = Objects.requireNonNull(database, "database");
        this.quotes = Objects.requireNonNull(quotes, "quotes");
        this.reviews = Objects.requireNonNull(reviews, "reviews");
        this.log = Objects.requireNonNull(log, "log");
        this.settings = Objects.requireNonNull(settings, "settings");
    }

    public LibrarySnapshot snapshot() {
        return new LibrarySnapshot(quotes.getAll().reversed(), reviews.findAll(), log.findAll(), settings.all());
    }

    /** Replaces every row in one transaction: either all of the backup lands, or nothing changes. */
    public void replaceAll(LibrarySnapshot snapshot) {
        database.inTransaction("restore the library", connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("DELETE FROM daily_log");
                statement.executeUpdate("DELETE FROM review_state");
                statement.executeUpdate("DELETE FROM quotes");
                statement.executeUpdate("DELETE FROM settings");
            }
            String quoteSql = "INSERT INTO quotes (id, book, quote, author, category, created_at) VALUES (?, ?, ?, ?, ?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(quoteSql)) {
                for (Quote quote : snapshot.quotes()) {
                    statement.setInt(1, quote.id());
                    statement.setString(2, quote.book());
                    statement.setString(3, quote.quote());
                    statement.setString(4, quote.author());
                    statement.setString(5, quote.category());
                    statement.setString(6, Objects.requireNonNullElse(quote.createdAt(), Instant.EPOCH).toString());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            for (ReviewState state : snapshot.reviewStates()) {
                ReviewDao.save(connection, state);
            }
            for (DailyEntry entry : snapshot.dailyLog()) {
                DailyLogDao.save(connection, entry);
            }
            String settingSql = "INSERT INTO settings (key, value) VALUES (?, ?)";
            try (PreparedStatement statement = connection.prepareStatement(settingSql)) {
                for (Map.Entry<String, String> setting : snapshot.settings().entrySet()) {
                    statement.setString(1, setting.getKey());
                    statement.setString(2, setting.getValue());
                    statement.addBatch();
                }
                statement.executeBatch();
            }
            return null;
        });
    }
}
