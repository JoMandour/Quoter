package com.quoter;

import java.time.Clock;
import java.util.Objects;

import com.quoter.dao.BackupDao;
import com.quoter.dao.DailyLogDao;
import com.quoter.dao.QuoteDao;
import com.quoter.dao.ReviewDao;
import com.quoter.dao.SettingsDao;
import com.quoter.db.Database;
import com.quoter.db.SchemaMigrator;
import com.quoter.service.AppSettings;
import com.quoter.service.BackupService;
import com.quoter.service.ReviewService;

/**
 * Minimal service locator. JavaFX instantiates FXML controllers itself, so the
 * controllers pull their dependencies from here instead of receiving them
 * through constructors.
 */
public final class AppContext {

    private static Database database;
    private static Clock clock;
    private static QuoteDao quoteDao;
    private static ReviewDao reviewDao;
    private static DailyLogDao dailyLogDao;
    private static SettingsDao settingsDao;
    private static AppSettings appSettings;
    private static ReviewService reviewService;
    private static BackupService backupService;

    static {
        use(Database.defaultDatabase(), Clock.systemDefaultZone());
    }

    private AppContext() {
    }

    /** Re-wires all DAOs and services against the supplied database and clock. */
    public static synchronized void use(Database newDatabase, Clock newClock) {
        database = Objects.requireNonNull(newDatabase, "database");
        clock = Objects.requireNonNull(newClock, "clock");
        quoteDao = new QuoteDao(database, clock);
        reviewDao = new ReviewDao(database);
        dailyLogDao = new DailyLogDao(database);
        settingsDao = new SettingsDao(database);
        appSettings = new AppSettings(settingsDao);
        reviewService = new ReviewService(quoteDao, reviewDao, dailyLogDao, clock);
        backupService = new BackupService(
                new BackupDao(database, quoteDao, reviewDao, dailyLogDao, settingsDao), clock);
    }

    public static synchronized int initDatabase() {
        return new SchemaMigrator(database, clock).migrate();
    }

    public static synchronized Database database() {
        return database;
    }

    public static synchronized Clock clock() {
        return clock;
    }

    public static synchronized QuoteDao quotes() {
        return quoteDao;
    }

    public static synchronized ReviewDao reviews() {
        return reviewDao;
    }

    public static synchronized DailyLogDao dailyLog() {
        return dailyLogDao;
    }

    public static synchronized SettingsDao settingsDao() {
        return settingsDao;
    }

    public static synchronized AppSettings settings() {
        return appSettings;
    }

    public static synchronized ReviewService reviewService() {
        return reviewService;
    }

    public static synchronized BackupService backupService() {
        return backupService;
    }

    public static synchronized void setQuoteDao(QuoteDao dao) {
        quoteDao = Objects.requireNonNull(dao, "dao");
        reviewService = new ReviewService(quoteDao, reviewDao, dailyLogDao, clock);
        backupService = new BackupService(
                new BackupDao(database, quoteDao, reviewDao, dailyLogDao, settingsDao), clock);
    }
}
