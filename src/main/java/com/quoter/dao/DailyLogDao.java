package com.quoter.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.quoter.db.Database;
import com.quoter.model.DailyEntry;
import com.quoter.model.ReviewState;

public final class DailyLogDao {

    private static final String SELECT = """
        SELECT day, quote_id, reflection, outcome, prior_step, prior_due_on, prior_last_shown_on,
               prior_kept, prior_rest_count, updated_at
        FROM daily_log
        """;

    private final Database database;

    public DailyLogDao(Database database) {
        this.database = Objects.requireNonNull(database, "database");
    }

    public Optional<DailyEntry> find(LocalDate day) {
        return database.withConnection("fetch today's entry", connection -> {
            try (PreparedStatement statement = connection.prepareStatement(SELECT + " WHERE day = ?")) {
                statement.setString(1, day.toString());
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.<DailyEntry>empty();
                }
            }
        });
    }

    public List<DailyEntry> findAll() {
        return query("fetch daily log", SELECT + " ORDER BY day", null);
    }

    public List<DailyEntry> findByQuote(int quoteId) {
        return query("fetch reflections", SELECT + " WHERE quote_id = ? ORDER BY day", quoteId);
    }

    /** Every day the user came back, newest first. */
    public List<LocalDate> visitedDays() {
        return database.withConnection("fetch visited days", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery("SELECT day FROM daily_log ORDER BY day DESC")) {
                List<LocalDate> days = new ArrayList<>();
                while (resultSet.next()) {
                    days.add(LocalDate.parse(resultSet.getString(1)));
                }
                return days;
            }
        });
    }

    /**
     * Records today's pick together with the scheduling change it caused, in a
     * single transaction, so a crash can never leave one without the other.
     */
    public void recordPick(DailyEntry entry, ReviewState scheduledState) {
        database.inTransaction("record today's quote", connection -> {
            save(connection, entry);
            ReviewDao.save(connection, scheduledState);
            return null;
        });
    }

    /** Stores the decision and the resulting review state together. */
    public void recordDecision(DailyEntry entry, ReviewState decidedState) {
        recordPick(entry, decidedState);
    }

    public void save(DailyEntry entry) {
        database.withConnection("save daily entry", connection -> {
            save(connection, entry);
            return null;
        });
    }

    static void save(Connection connection, DailyEntry entry) throws SQLException {
        String sql = """
            INSERT INTO daily_log (day, quote_id, reflection, outcome, prior_step, prior_due_on,
                                   prior_last_shown_on, prior_kept, prior_rest_count, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT(day) DO UPDATE SET
                quote_id = excluded.quote_id,
                reflection = excluded.reflection,
                outcome = excluded.outcome,
                prior_step = excluded.prior_step,
                prior_due_on = excluded.prior_due_on,
                prior_last_shown_on = excluded.prior_last_shown_on,
                prior_kept = excluded.prior_kept,
                prior_rest_count = excluded.prior_rest_count,
                updated_at = excluded.updated_at
            """;
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, entry.day().toString());
            setInteger(statement, 2, entry.quoteId());
            statement.setString(3, entry.reflection());
            if (entry.outcome() == null) {
                statement.setNull(4, Types.VARCHAR);
            } else {
                statement.setString(4, entry.outcome().name());
            }
            ReviewState prior = entry.priorState();
            setInteger(statement, 5, prior == null ? null : prior.step());
            ReviewDao.setDate(statement, 6, prior == null ? null : prior.dueOn());
            ReviewDao.setDate(statement, 7, prior == null ? null : prior.lastShownOn());
            setInteger(statement, 8, prior == null ? null : (prior.kept() ? 1 : 0));
            setInteger(statement, 9, prior == null ? null : prior.restCount());
            statement.setString(10, entry.updatedAt().toString());
            statement.executeUpdate();
        }
    }

    private List<DailyEntry> query(String action, String sql, Integer quoteId) {
        return database.withConnection(action, connection -> {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                if (quoteId != null) {
                    statement.setInt(1, quoteId);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<DailyEntry> entries = new ArrayList<>();
                    while (resultSet.next()) {
                        entries.add(mapRow(resultSet));
                    }
                    return entries;
                }
            }
        });
    }

    static DailyEntry mapRow(ResultSet resultSet) throws SQLException {
        Integer quoteId = getInteger(resultSet, "quote_id");
        Integer priorStep = getInteger(resultSet, "prior_step");
        ReviewState prior = null;
        if (priorStep != null && quoteId != null && resultSet.getString("prior_due_on") != null) {
            prior = new ReviewState(
                    quoteId,
                    priorStep,
                    LocalDate.parse(resultSet.getString("prior_due_on")),
                    ReviewDao.parseDate(resultSet.getString("prior_last_shown_on")),
                    Integer.valueOf(1).equals(getInteger(resultSet, "prior_kept")),
                    Objects.requireNonNullElse(getInteger(resultSet, "prior_rest_count"), 0));
        }
        String outcome = resultSet.getString("outcome");
        return new DailyEntry(
                LocalDate.parse(resultSet.getString("day")),
                quoteId,
                resultSet.getString("reflection"),
                outcome == null ? null : DailyEntry.Outcome.valueOf(outcome),
                prior,
                Instant.parse(resultSet.getString("updated_at")));
    }

    private static void setInteger(PreparedStatement statement, int index, Integer value) throws SQLException {
        if (value == null) {
            statement.setNull(index, Types.INTEGER);
        } else {
            statement.setInt(index, value);
        }
    }

    private static Integer getInteger(ResultSet resultSet, String column) throws SQLException {
        int value = resultSet.getInt(column);
        return resultSet.wasNull() ? null : value;
    }
}
