package com.quoter.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Objects;

/**
 * Owns the SQLite file location and hands out connections. Keeping the path in
 * an instance (instead of a static initializer) makes the data layer testable
 * against a temporary database.
 */
public final class Database {

    private final Path file;

    public Database(Path file) {
        this.file = Objects.requireNonNull(file, "file").toAbsolutePath();
    }

    public static Database defaultDatabase() {
        Path appDir = Paths.get(System.getProperty("user.home"), ".quoter");
        return new Database(appDir.resolve("Quotes.db"));
    }

    public Path file() {
        return file;
    }

    @FunctionalInterface
    public interface SqlWork<T> {
        T run(Connection connection) throws SQLException;
    }

    public <T> T withConnection(String action, SqlWork<T> work) {
        createParentDirectory();
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file)) {
            try (Statement statement = connection.createStatement()) {
                statement.execute("PRAGMA foreign_keys = ON");
            }
            return work.run(connection);
        } catch (SQLException e) {
            throw new DataAccessException("Failed to " + action, e);
        }
    }

    /** Runs {@code work} in a single transaction, rolling back on any failure. */
    public <T> T inTransaction(String action, SqlWork<T> work) {
        return withConnection(action, connection -> {
            connection.setAutoCommit(false);
            try {
                T result = work.run(connection);
                connection.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                connection.rollback();
                throw e;
            } finally {
                connection.setAutoCommit(true);
            }
        });
    }

    private void createParentDirectory() {
        Path parent = file.getParent();
        if (parent == null) {
            return;
        }
        try {
            Files.createDirectories(parent);
        } catch (IOException e) {
            throw new DataAccessException("Failed to create database directory " + parent, e);
        }
    }
}
