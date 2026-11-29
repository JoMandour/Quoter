package com.quoter.db;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.quoter.dao.QuoteDao;
import com.quoter.model.Quote;

class SchemaMigratorTest {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-11-29T09:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path tempDir;

    @Test
    void freshDatabaseReachesLatestVersion() throws Exception {
        Path dbFile = tempDir.resolve("fresh.db");
        Database database = new Database(dbFile);
        SchemaMigrator migrator = new SchemaMigrator(database, FIXED_CLOCK);

        int version = migrator.migrate();

        assertEquals(SchemaMigrator.LATEST_VERSION, version);
        assertEquals(SchemaMigrator.LATEST_VERSION, migrator.currentVersion());
        database.withConnection("verify tables", connection -> {
            assertTrue(SchemaMigrator.tableExists(connection, "quotes"));
            assertTrue(SchemaMigrator.tableExists(connection, "review_state"));
            assertTrue(SchemaMigrator.tableExists(connection, "daily_log"));
            assertTrue(SchemaMigrator.tableExists(connection, "settings"));
            assertTrue(SchemaMigrator.columnExists(connection, "quotes", "created_at"));
            return null;
        });
    }

    @Test
    void upgradesPreMigrationQuotesTableWithBackupAndPreservesRows() throws Exception {
        Path dbFile = tempDir.resolve("v0.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE quotes (
                    id INTEGER PRIMARY KEY,
                    book TEXT NOT NULL,
                    quote TEXT NOT NULL,
                    author TEXT NOT NULL,
                    category TEXT NOT NULL
                )
                """);
            statement.execute("""
                INSERT INTO quotes (id, book, quote, author, category)
                VALUES (7, 'Meditations', 'Waste no more time arguing.', 'Marcus Aurelius', 'Stoicism')
                """);
        }

        Database database = new Database(dbFile);
        int version = new SchemaMigrator(database, FIXED_CLOCK).migrate();

        assertEquals(SchemaMigrator.LATEST_VERSION, version);
        assertTrue(Files.exists(tempDir.resolve("v0.db.v0.bak")));

        List<Quote> quotes = new QuoteDao(database, FIXED_CLOCK).getAll();
        assertEquals(1, quotes.size());
        Quote saved = quotes.getFirst();
        assertEquals(7, saved.id());
        assertEquals("Meditations", saved.book());
        assertEquals("Waste no more time arguing.", saved.quote());
        assertNotNull(saved.createdAt());
    }

    @Test
    void upgradesLegacyBookshelfTableAndDropsOldTable() throws Exception {
        Path dbFile = tempDir.resolve("bookshelf.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE Bookshelf (
                    id INTEGER PRIMARY KEY,
                    Book TEXT NOT NULL,
                    Quote TEXT NOT NULL,
                    Author TEXT NOT NULL,
                    Category TEXT NOT NULL
                )
                """);
            statement.execute("""
                INSERT INTO Bookshelf (Book, Quote, Author, Category)
                VALUES ('Walden', 'Simplify, simplify.', 'Thoreau', 'Essays')
                """);
        }

        Database database = new Database(dbFile);
        new SchemaMigrator(database, FIXED_CLOCK).migrate();

        assertTrue(Files.exists(tempDir.resolve("bookshelf.db.v0.bak")));
        database.withConnection("verify legacy table removed", connection -> {
            assertFalse(SchemaMigrator.tableExists(connection, "Bookshelf"));
            return null;
        });
        List<Quote> quotes = new QuoteDao(database, FIXED_CLOCK).getAll();
        assertEquals(1, quotes.size());
        assertEquals("Walden", quotes.getFirst().book());
    }

    @Test
    void migrateIsIdempotent() {
        Database database = new Database(tempDir.resolve("idem.db"));
        SchemaMigrator migrator = new SchemaMigrator(database, FIXED_CLOCK);

        assertEquals(SchemaMigrator.LATEST_VERSION, migrator.migrate());
        assertEquals(SchemaMigrator.LATEST_VERSION, migrator.migrate());
    }

    @Test
    void rejectsDatabaseFromNewerVersion() throws Exception {
        Path dbFile = tempDir.resolve("future.db");
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.toAbsolutePath());
             Statement statement = connection.createStatement()) {
            statement.execute("PRAGMA user_version = " + (SchemaMigrator.LATEST_VERSION + 1));
        }

        SchemaMigrator migrator = new SchemaMigrator(new Database(dbFile), FIXED_CLOCK);
        assertThrows(DataAccessException.class, migrator::migrate);
    }

    @Test
    void foreignKeysCascadeFromQuoteToReviewState() throws Exception {
        Database database = new Database(tempDir.resolve("fk.db"));
        new SchemaMigrator(database, FIXED_CLOCK).migrate();
        QuoteDao dao = new QuoteDao(database, FIXED_CLOCK);
        Quote q = dao.insert(new Quote("Book", "Text", "Author", "Cat"));

        database.withConnection("insert review state", connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("INSERT INTO review_state (quote_id, step, due_on) VALUES ("
                        + q.id() + ", 1, '2026-12-01')");
            }
            return null;
        });

        assertTrue(dao.delete(q.id()));
        database.withConnection("check cascade", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet rs = statement.executeQuery("SELECT COUNT(*) FROM review_state")) {
                assertEquals(0, rs.getInt(1));
            }
            return null;
        });
    }
}
