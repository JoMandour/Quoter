package com.quoter.dao;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.logging.Logger;

import com.quoter.db.Database;
import com.quoter.db.SchemaMigrator;
import com.quoter.model.Quote;

public final class QuoteDao {

    private static final Logger LOG = Logger.getLogger(QuoteDao.class.getName());

    private static final String SELECT_COLUMNS = "id, book, quote, author, category, created_at";

    private final Database database;
    private final Clock clock;

    public QuoteDao(Database database) {
        this(database, Clock.systemDefaultZone());
    }

    public QuoteDao(Database database, Clock clock) {
        this.database = Objects.requireNonNull(database, "database");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Brings the whole schema up to date. Kept under its historical name; the
     * real work lives in {@link SchemaMigrator}.
     */
    public void createTable() {
        new SchemaMigrator(database, clock).migrate();
        LOG.fine("Quotes table is ready.");
    }

    /** Inserts the quote and returns it with its generated id and timestamp. */
    public Quote insert(Quote quote) {
        return database.withConnection("insert a quote", connection -> insertOne(connection, quote));
    }

    /** Inserts all quotes in one transaction. */
    public int insertAll(List<Quote> quotes) {
        return database.inTransaction("insert quotes", connection -> {
            for (Quote quote : quotes) {
                insertOne(connection, quote);
            }
            return quotes.size();
        });
    }

    private Quote insertOne(java.sql.Connection connection, Quote quote) throws SQLException {
        Instant createdAt = quote.createdAt() != null ? quote.createdAt() : Instant.now(clock);
        String sql = "INSERT INTO quotes (book, quote, author, category, created_at) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bindQuote(statement, quote, 1);
            statement.setString(5, createdAt.toString());
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                int id = keys.next() ? keys.getInt(1) : 0;
                return new Quote(id, quote.book(), quote.quote(), quote.author(), quote.category(), createdAt);
            }
        }
    }

    public List<Quote> getAll() {
        return database.withConnection("fetch all quotes", connection -> {
            String sql = "SELECT " + SELECT_COLUMNS + " FROM quotes ORDER BY id DESC";
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(sql)) {
                return mapAll(resultSet);
            }
        });
    }

    public Optional<Quote> findById(int id) {
        return database.withConnection("fetch a quote", connection -> {
            String sql = "SELECT " + SELECT_COLUMNS + " FROM quotes WHERE id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, id);
                try (ResultSet resultSet = statement.executeQuery()) {
                    return resultSet.next() ? Optional.of(mapRow(resultSet)) : Optional.<Quote>empty();
                }
            }
        });
    }

    public int count() {
        return database.withConnection("count quotes", connection -> {
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) FROM quotes")) {
                return resultSet.next() ? resultSet.getInt(1) : 0;
            }
        });
    }

    public List<String> distinctCategories() {
        return database.withConnection("fetch distinct categories", connection -> {
            String sql = "SELECT DISTINCT category FROM quotes "
                    + "WHERE TRIM(category) != '' ORDER BY category ASC";
            List<String> categories = new ArrayList<>();
            try (Statement statement = connection.createStatement();
                 ResultSet resultSet = statement.executeQuery(sql)) {
                while (resultSet.next()) {
                    categories.add(resultSet.getString("category"));
                }
            }
            return categories;
        });
    }

    public List<Quote> search(String keyword) {
        return database.withConnection("search quotes", connection -> {
            String sql = "SELECT " + SELECT_COLUMNS + " FROM quotes "
                    + "WHERE book LIKE ? OR quote LIKE ? OR author LIKE ? OR category LIKE ? "
                    + "ORDER BY id DESC";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                String pattern = "%" + keyword + "%";
                for (int index = 1; index <= 4; index++) {
                    statement.setString(index, pattern);
                }
                try (ResultSet resultSet = statement.executeQuery()) {
                    return mapAll(resultSet);
                }
            }
        });
    }

    public boolean delete(int id) {
        return database.withConnection("delete a quote", connection -> {
            String sql = "DELETE FROM quotes WHERE id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setInt(1, id);
                return statement.executeUpdate() > 0;
            }
        });
    }

    public boolean update(Quote quote) {
        return database.withConnection("update a quote", connection -> {
            String sql = "UPDATE quotes SET book = ?, quote = ?, author = ?, category = ? WHERE id = ?";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bindQuote(statement, quote, 1);
                statement.setInt(5, quote.id());
                return statement.executeUpdate() > 0;
            }
        });
    }

    private static void bindQuote(PreparedStatement statement, Quote quote, int startIndex) throws SQLException {
        statement.setString(startIndex, quote.book());
        statement.setString(startIndex + 1, quote.quote());
        statement.setString(startIndex + 2, quote.author());
        statement.setString(startIndex + 3, quote.category());
    }

    private static List<Quote> mapAll(ResultSet resultSet) throws SQLException {
        List<Quote> quotes = new ArrayList<>();
        while (resultSet.next()) {
            quotes.add(mapRow(resultSet));
        }
        return quotes;
    }

    static Quote mapRow(ResultSet resultSet) throws SQLException {
        String createdAt = resultSet.getString("created_at");
        return new Quote(
                resultSet.getInt("id"),
                resultSet.getString("book"),
                resultSet.getString("quote"),
                resultSet.getString("author"),
                resultSet.getString("category"),
                createdAt == null ? null : Instant.parse(createdAt));
    }
}
