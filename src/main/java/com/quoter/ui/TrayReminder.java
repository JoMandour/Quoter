package com.quoter.ui;

import java.awt.AWTException;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.imageio.ImageIO;

import com.quoter.db.DataAccessException;
import com.quoter.service.AppSettings;
import com.quoter.service.ReminderSchedule;
import com.quoter.service.ReviewService;

import javafx.application.Platform;

/**
 * Optional daily system-tray reminder. Keeps the app alive in the tray when
 * enabled and only nudges if the user has not opened Today yet.
 */
public final class TrayReminder {

    private static final Logger LOG = Logger.getLogger(TrayReminder.class.getName());

    private final AppSettings settings;
    private final ReviewService reviewService;
    private final Clock clock;
    private final Runnable onOpenToday;
    private final Runnable onQuit;
    private final ScheduledExecutorService scheduler;

    private TrayIcon trayIcon;
    private ScheduledFuture<?> nextTick;
    private boolean stopped;

    public TrayReminder(AppSettings settings, ReviewService reviewService, Clock clock,
                        Runnable onOpenToday, Runnable onQuit) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.reviewService = Objects.requireNonNull(reviewService, "reviewService");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.onOpenToday = Objects.requireNonNull(onOpenToday, "onOpenToday");
        this.onQuit = Objects.requireNonNull(onQuit, "onQuit");
        this.scheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "quoter-reminder");
            thread.setDaemon(true);
            return thread;
        });
    }

    public static boolean isTraySupported() {
        try {
            return !GraphicsEnvironment.isHeadless() && SystemTray.isSupported();
        } catch (Throwable t) {
            return false;
        }
    }

    /** Applies current reminder settings: installs or removes the tray icon and schedules the next check. */
    public synchronized void applySettings() {
        if (stopped) {
            return;
        }
        cancelNextTick();
        if (!settings.reminderEnabled() || !isTraySupported()) {
            removeTrayIcon();
            Platform.setImplicitExit(true);
            return;
        }
        if (installTrayIcon()) {
            Platform.setImplicitExit(false);
            scheduleNext();
        } else {
            Platform.setImplicitExit(true);
        }
    }

    public synchronized boolean isKeepingAppInTray() {
        return !stopped && settings.reminderEnabled() && trayIcon != null;
    }

    public synchronized void stop() {
        stopped = true;
        cancelNextTick();
        scheduler.shutdownNow();
        removeTrayIcon();
    }

    private void cancelNextTick() {
        if (nextTick != null) {
            nextTick.cancel(false);
            nextTick = null;
        }
    }

    private void scheduleNext() {
        if (stopped || !settings.reminderEnabled()) {
            return;
        }
        Duration delay = ReminderSchedule.delayUntilNext(settings.reminderTime(), ZonedDateTime.now(clock));
        long delayMs = Math.max(1000L, delay.toMillis());
        nextTick = scheduler.schedule(this::onTimerFired, delayMs, TimeUnit.MILLISECONDS);
    }

    private void onTimerFired() {
        boolean shouldNotify = false;
        try {
            shouldNotify = ReminderSchedule.shouldRemind(reviewService.hasVisitedToday());
        } catch (DataAccessException e) {
            LOG.log(Level.WARNING, "Could not check today's visit status for reminder", e);
        }
        synchronized (this) {
            if (stopped) {
                return;
            }
            if (shouldNotify && trayIcon != null) {
                trayIcon.displayMessage("Quoter", "Today\u2019s passage is waiting for you.",
                        TrayIcon.MessageType.NONE);
            }
            scheduleNext();
        }
    }

    private boolean installTrayIcon() {
        if (trayIcon != null) {
            return true;
        }
        try {
            Image image = loadIcon();
            if (image == null) {
                LOG.warning("Missing /icon.png for system tray reminder.");
                return false;
            }
            PopupMenu menu = new PopupMenu();
            MenuItem openItem = new MenuItem("Open Today");
            openItem.addActionListener(event -> Platform.runLater(onOpenToday));
            MenuItem quitItem = new MenuItem("Quit Quoter");
            quitItem.addActionListener(event -> Platform.runLater(onQuit));
            menu.add(openItem);
            menu.addSeparator();
            menu.add(quitItem);

            TrayIcon icon = new TrayIcon(image, "Quoter", menu);
            icon.setImageAutoSize(true);
            icon.addActionListener(event -> Platform.runLater(onOpenToday));
            SystemTray.getSystemTray().add(icon);
            trayIcon = icon;
            return true;
        } catch (AWTException | IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "Could not install system tray icon", e);
            return false;
        }
    }

    private void removeTrayIcon() {
        if (trayIcon == null) {
            return;
        }
        try {
            SystemTray.getSystemTray().remove(trayIcon);
        } catch (RuntimeException e) {
            LOG.log(Level.FINE, "Ignoring tray icon removal error", e);
        } finally {
            trayIcon = null;
        }
    }

    private static Image loadIcon() throws IOException {
        try (InputStream stream = TrayReminder.class.getResourceAsStream("/icon.png")) {
            return stream == null ? null : ImageIO.read(stream);
        }
    }
}
