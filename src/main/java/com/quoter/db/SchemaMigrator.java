package com.quoter.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.logging.Logger;

/**
 * Brings a database file up to {@link #LATEST_VERSION} using SQLite's
 * {@code PRAGMA user_version}. Each step runs in its own transaction and bumps
 * the version in the same transaction, so a failed step leaves the file at the
 * previous, consistent version.
 *
 * <p>Steps are append-only: never edit a released step, add a new one.
 */
public final class SchemaMigrator {

    private static final Logger LOG = Logger.getLogger(SchemaMigrator.class.getName());

    @FunctionalInterface
    private interface Step {
        void apply(Connection connection) throws SQLException;
    }

    private record Migration(int version, String description, Step step) {
    }

    private final Database database;
    private final Clock clock;
    private final List<Migration> migrations;

    public static final int LATEST_VERSION = 4;

    public SchemaMigrator(Database database) {
        this(database, Clock.systemDefaultZone());
    }

    public SchemaMigrator(Database database, Clock clock) {
        this.database = Objects.requireNonNull(database, "database");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.migrations = List.of(
                new Migration(1, "quotes table", SchemaMigrator::createQuotesTable),
                new Migration(2, "quotes.created_at", this::addCreatedAt),
                new Migration(3, "review state and daily log", SchemaMigrator::createReviewTables),
                new Migration(4, "settings", SchemaMigrator::createSettingsTable));
    }

    /** Applies every pending step and returns the resulting schema version. */
    public int migrate() {
        int current = currentVersion();
        if (current > LATEST_VERSION) {
            throw new DataAccessException("The database was created by a newer version of Quoter (schema "
                    + current + ", this build understands " + LATEST_VERSION + ").", null);
        }
        if (current == LATEST_VERSION) {
            return current;
        }
        backupBeforeUpgrade(current);
        for (Migration migration : migrations) {
            if (migration.version() <= current) {
                continue;
            }
            database.inTransaction("migrate schema to v" + migration.version(), connection -> {
                migration.step().apply(connection);
                try (Statement statement = connection.createStatement()) {
                    statement.execute("PRAGMA user_version = " + migration.version());
                }
                return null;
            });
            LOG.info(() -> "Schema migrated to v" + migration.version() + " (" + migration.description() + ").");
        }
        return LATEST_VERSION;
    }

    public int currentVersion() {
        return database.withConnection("read schema version", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery("PRAGMA user_version")) {
                return resultSet.next() ? resultSet.getInt(1) : 0;
            }
        });
    }

    /**
     * Copies an existing, non-empty database aside before the first upgrade
     * step touches it. Old data survives even if something goes badly wrong.
     */
    private void backupBeforeUpgrade(int fromVersion) {
        Path file = database.file();
        try {
            if (!Files.exists(file) || Files.size(file) == 0 || !hasUserTables()) {
                return;
            }
            Path backup = file.resolveSibling(file.getFileName() + ".v" + fromVersion + ".bak");
            if (!Files.exists(backup)) {
                Files.copy(file, backup, StandardCopyOption.COPY_ATTRIBUTES);
                LOG.info(() -> "Backed up the database to " + backup + " before upgrading.");
            }
        } catch (IOException e) {
            throw new DataAccessException("Failed to back up the database before upgrading", e);
        }
    }

    private boolean hasUserTables() {
        return database.withConnection("inspect tables", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(
                         "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")) {
                return resultSet.next();
            }
        });
    }

    // ----- v1 ---------------------------------------------------------------

    private static void createQuotesTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS quotes (
                    id INTEGER PRIMARY KEY,
                    book TEXT NOT NULL,
                    quote TEXT NOT NULL,
                    author TEXT NOT NULL,
                    category TEXT NOT NULL
                )
                """);
        }
        migrateLegacyBookshelf(connection);
    }

    /**
     * Earlier versions used a {@code Bookshelf} table with PascalCase columns.
     * Move any existing rows into {@code quotes} so upgrades do not lose data.
     */
    private static void migrateLegacyBookshelf(Connection connection) throws SQLException {
        if (!tableExists(connection, "Bookshelf")) {
            return;
        }
        LOG.info("Migrating the legacy Bookshelf table into quotes.");
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("""
                INSERT OR IGNORE INTO quotes (id, book, quote, author, category)
                SELECT id, Book, Quote, Author, Category FROM Bookshelf
                """);
            statement.execute("DROP TABLE Bookshelf");
        }
    }

    // ----- v2 ---------------------------------------------------------------

    private void addCreatedAt(Connection connection) throws SQLException {
        if (!columnExists(connection, "quotes", "created_at")) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("ALTER TABLE quotes ADD COLUMN created_at TEXT");
            }
        }
        // Existing rows get the upgrade moment; ids still preserve their order.
        try (PreparedStatement statement = connection.prepareStatement(
                "UPDATE quotes SET created_at = ? WHERE created_at IS NULL")) {
            statement.setString(1, Instant.now(clock).toString());
            statement.executeUpdate();
        }
    }

    // ----- v3 ---------------------------------------------------------------

    private static void createReviewTables(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS review_state (
                    quote_id INTEGER PRIMARY KEY REFERENCES quotes(id) ON DELETE CASCADE,
                    step INTEGER NOT NULL DEFAULT 0,
                    due_on TEXT NOT NULL,
                    last_shown_on TEXT,
                    kept INTEGER NOT NULL DEFAULT 0,
                    rest_count INTEGER NOT NULL DEFAULT 0
                )
                """);
            statement.execute("""
                CREATE TABLE IF NOT EXISTS daily_log (
                    day TEXT PRIMARY KEY,
                    quote_id INTEGER REFERENCES quotes(id) ON DELETE SET NULL,
                    reflection TEXT NOT NULL DEFAULT '',
                    outcome TEXT,
                    prior_step INTEGER,
                    prior_due_on TEXT,
                    prior_last_shown_on TEXT,
                    prior_kept INTEGER,
                    prior_rest_count INTEGER,
                    updated_at TEXT NOT NULL
                )
                """);
            statement.execute("CREATE INDEX IF NOT EXISTS idx_daily_log_quote ON daily_log(quote_id)");
        }
    }

    // ----- v4 ---------------------------------------------------------------

    private static void createSettingsTable(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                CREATE TABLE IF NOT EXISTS settings (
                    key TEXT PRIMARY KEY,
                    value TEXT NOT NULL
                )
                """);
        }
    }

    // ----- helpers ----------------------------------------------------------

    static boolean tableExists(Connection connection, String name) throws SQLException {
        String sql = "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, name);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        }
    }

    static boolean columnExists(Connection connection, String table, String column) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA table_info(" + table + ")")) {
            while (resultSet.next()) {
                if (column.equalsIgnoreCase(resultSet.getString("name"))) {
                    return true;
                }
            }
            return false;
        }
    }
}
