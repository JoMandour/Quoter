package com.quoter.service;

import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Objects;
import java.util.Optional;

import com.quoter.dao.SettingsDao;

/** Typed access to the handful of preferences Quoter remembers. */
public final class AppSettings {

    static final String CARD_PRESET = "card.preset";
    static final String CARD_LAYOUT = "card.layout";
    static final String CARD_SIZE = "card.size";
    static final String CARD_SCALE = "card.scale";
    static final String EXPORT_DIR = "export.dir";
    static final String REMINDER_ENABLED = "reminder.enabled";
    static final String REMINDER_TIME = "reminder.time";
    static final String ONBOARDING_DISMISSED = "onboarding.dismissed";

    public static final LocalTime DEFAULT_REMINDER_TIME = LocalTime.of(9, 0);

    private final SettingsDao dao;

    public AppSettings(SettingsDao dao) {
        this.dao = Objects.requireNonNull(dao, "dao");
    }

    public Optional<String> cardPreset() {
        return dao.get(CARD_PRESET);
    }

    public Optional<String> cardLayout() {
        return dao.get(CARD_LAYOUT);
    }

    public Optional<String> cardSize() {
        return dao.get(CARD_SIZE);
    }

    public int cardScale() {
        return dao.get(CARD_SCALE).map(AppSettings::parseIntOrOne).orElse(1);
    }

    public void rememberCardStyle(String presetId, String layout, String size, int scale) {
        dao.put(CARD_PRESET, presetId);
        dao.put(CARD_LAYOUT, layout);
        dao.put(CARD_SIZE, size);
        dao.put(CARD_SCALE, Integer.toString(scale));
    }

    public Optional<String> exportDirectory() {
        return dao.get(EXPORT_DIR);
    }

    public void setExportDirectory(String directory) {
        dao.put(EXPORT_DIR, directory);
    }

    public boolean reminderEnabled() {
        return dao.get(REMINDER_ENABLED).map(Boolean::parseBoolean).orElse(false);
    }

    public void setReminderEnabled(boolean enabled) {
        dao.put(REMINDER_ENABLED, Boolean.toString(enabled));
    }

    public LocalTime reminderTime() {
        return dao.get(REMINDER_TIME).flatMap(AppSettings::parseTime).orElse(DEFAULT_REMINDER_TIME);
    }

    public void setReminderTime(LocalTime time) {
        dao.put(REMINDER_TIME, time.withSecond(0).withNano(0).toString());
    }

    public boolean onboardingDismissed() {
        return dao.get(ONBOARDING_DISMISSED).map(Boolean::parseBoolean).orElse(false);
    }

    public void dismissOnboarding() {
        dao.put(ONBOARDING_DISMISSED, "true");
    }

    private static Optional<LocalTime> parseTime(String value) {
        try {
            return Optional.of(LocalTime.parse(value));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    private static int parseIntOrOne(String value) {
        try {
            return Math.max(1, Integer.parseInt(value));
        } catch (NumberFormatException e) {
            return 1;
        }
    }
}
