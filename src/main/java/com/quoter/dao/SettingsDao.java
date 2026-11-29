package com.quoter.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.quoter.db.Database;

/** Plain key/value preferences stored next to the quotes, so backups carry them. */
public final class SettingsDao {

    private final Database database;

    public SettingsDao(Database database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public Optional<String> get(String key) {
        return database.withConnection("read a setting", connection -> {
            try (PreparedStatement statement = connection.prepareStatement("SELECT value FROM settings WHERE key = ?")) {
                statement.setString(1, key);
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(resultSet.getString(1)) : Optional.<String>empty();
                }
            }
        });
    }

    public void put(String key, String value) {
        database.withConnection("save a setting", connection -> {
            String sql = "INSERT INTO settings (key, value) VALUES (?, ?) "
                    + "ON CONFLICT(key) DO UPDATE SET value = excluded.value";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, key);
                statement.setString(2, Objects.requireNonNull(value, "value"));
                statement.executeUpdate();
            }
            return null;
        });
    }

    public Map<String, String> all() {
        return database.withConnection("read settings", connection -> {
            Map<String, String> values = new LinkedHashMap<>();
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery("SELECT key, value FROM settings ORDER BY key")) {
                while (resultSet.next()) {
                    values.put(resultSet.getString(1), resultSet.getString(2));
                }
            }
            return values;
        });
    }
}
