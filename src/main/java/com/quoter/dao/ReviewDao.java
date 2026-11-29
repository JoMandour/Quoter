package com.quoter.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.quoter.db.Database;
import com.quoter.model.ReviewState;

public final class ReviewDao {

    private static final String SELECT = "SELECT quote_id, step, due_on, last_shown_on, kept, rest_count FROM review_state";

    private final Database database;

    public ReviewDao(Database database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public Optional<ReviewState> find(int quoteId) {
        return database.withConnection("fetch review state", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(SELECT + " WHERE quote_id = ?")) {
                statement.setInt(1, quoteId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.<ReviewState>empty();
                }
            }
        });
    }

    public List<ReviewState> findAll() {
        return database.withConnection("fetch review states", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(SELECT + " ORDER BY quote_id")) {
                List<ReviewState> states = new ArrayList<>();
                while (resultSet.next()) {
                    states.add(mapRow(resultSet));
                }
                return states;
            }
        });
    }

    public List<Integer> keptQuoteIds() {
        return database.withConnection("fetch kept quotes", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(
                         "SELECT quote_id FROM review_state WHERE kept = 1 ORDER BY quote_id")) {
                List<Integer> ids = new ArrayList<>();
                while (resultSet.next()) {
                    ids.add(resultSet.getInt(1));
                }
                return ids;
            }
        });
    }

    public void save(ReviewState state) {
        database.withConnection("save review state", connection -> {
            save(connection, state);
            return null;
        });
    }

    public void delete(int quoteId) {
        database.withConnection("reset review state", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                    "DELETE FROM review_state WHERE quote_id = ?")) {
                statement.setInt(1, quoteId);
                statement.executeUpdate();
            }
            return null;
        });
    }

    static void save(Connection connection, ReviewState state) throws SQLException {
        String sql = """
            INSERT INTO review_state (quote_id, step, due_on, last_shown_on, kept, rest_count)
            VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(quote_id) DO UPDATE SET
                step = excluded.step,
                due_on = excluded.due_on,
                last_shown_on = excluded.last_shown_on,
                kept = excluded.kept,
                rest_count = excluded.rest_count
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, state.quoteId());
            statement.setInt(2, state.step());
            statement.setString(3, state.dueOn().toString());
            setDate(statement, 4, state.lastShownOn());
            statement.setInt(5, state.kept() ? 1 : 0);
            statement.setInt(6, state.restCount());
            statement.executeUpdate();
        }
    }

    static ReviewState mapRow(ResultSet resultSet) throws SQLException {
        return new ReviewState(
                resultSet.getInt("quote_id"),
                resultSet.getInt("step"),
                LocalDate.parse(resultSet.getString("due_on")),
                parseDate(resultSet.getString("last_shown_on")),
                resultSet.getInt("kept") == 1,
                resultSet.getInt("rest_count"));
    }

    static void setDate(PreparedStatement statement, int index, LocalDate date) throws SQLException {
        if (date == null) {
            statement.setNull(index, Types.VARCHAR);
        } else {
            statement.setString(index, date.toString());
        }
    }

    static LocalDate parseDate(String value) {
        return value == null ? null : LocalDate.parse(value);
    }
}
