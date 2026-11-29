package com.quoter.ui;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Consumer;

import com.quoter.AppContext;
import com.quoter.db.DataAccessException;
import com.quoter.model.DailyEntry;
import com.quoter.model.DailyEntry.Outcome;
import com.quoter.model.Quote;
import com.quoter.service.AppSettings;
import com.quoter.service.ReviewService;
import com.quoter.service.ReviewService.Today;
import com.quoter.service.StarterQuotes;

import javafx.animation.PauseTransition;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.util.Duration;

/**
 * The daily ritual view: one stable quote per day, private reflection with
 * debounced autosave, Keep/Rest resurfacing actions with an invisible ladder,
 * and a shortcut to press a card.
 */
public class TodayController {

    private static final DateTimeFormatter DATELINE_FORMAT =
            DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH);

    private final ReviewService reviewService = AppContext.reviewService();
    private final AppSettings settings = AppContext.settings();

    @FXML private HBox onboardingBox;
    @FXML private VBox emptyStateBox;
    @FXML private VBox ritualBox;
    @FXML private Label datelineLabel;
    @FXML private Label streakLabel;
    @FXML private Label quoteLabel;
    @FXML private Label attributionLabel;
    @FXML private VBox priorNoteBox;
    @FXML private Label priorNoteHeader;
    @FXML private Label priorNoteBody;
    @FXML private TextArea reflectionArea;
    @FXML private Label saveStatusLabel;
    @FXML private Button keepButton;
    @FXML private Button restButton;
    @FXML private Label footerLabel;

    private final PauseTransition autosaveDebounce = new PauseTransition(Duration.millis(400));

    private Runnable onNewEntry;
    private Consumer<Quote> onMakeCard;
    private Today currentToday;
    private LocalDate renderedDay;
    private String lastSavedReflection = "";
    private boolean loading;

    @FXML
    public void initialize() {
        autosaveDebounce.setOnFinished(event -> flushReflection());

        reflectionArea.textProperty().addListener((obs, oldVal, newVal) -> {
            if (loading || currentToday == null) {
                return;
            }
            saveStatusLabel.setText("Saving\u2026");
            autosaveDebounce.playFromStart();
        });

        reflectionArea.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (!isFocused) {
                flushReflection();
            }
        });

        refresh();
    }

    public void setOnNewEntry(Runnable onNewEntry) {
        this.onNewEntry = onNewEntry;
    }

    public void setOnMakeCard(Consumer<Quote> onMakeCard) {
        this.onMakeCard = onMakeCard;
    }

    /** Re-reads today's quote and refreshes the UI. */
    public void refresh() {
        autosaveDebounce.stop();
        loading = true;
        try {
            boolean showOnboarding = !settings.onboardingDismissed();
            setVisibleManaged(onboardingBox, showOnboarding);

            renderedDay = reviewService.today();
            Optional<Today> maybeToday = reviewService.todaysQuote();
            if (maybeToday.isEmpty()) {
                currentToday = null;
                lastSavedReflection = "";
                setVisibleManaged(emptyStateBox, true);
                setVisibleManaged(ritualBox, false);
                return;
            }

            currentToday = maybeToday.get();
            setVisibleManaged(emptyStateBox, false);
            setVisibleManaged(ritualBox, true);

            datelineLabel.setText(renderedDay.format(DATELINE_FORMAT).toUpperCase(Locale.ROOT));
            updateStreak();

            Quote quote = currentToday.quote();
            quoteLabel.setText("\u201C" + quote.quote() + "\u201D");

            String attribution = quote.attribution();
            if (attribution.isBlank()) {
                setVisibleManaged(attributionLabel, false);
            } else {
                attributionLabel.setText("\u2014 " + attribution);
                setVisibleManaged(attributionLabel, true);
            }

            Optional<DailyEntry> prior = reviewService.previousReflection(quote.id());
            if (prior.isPresent()) {
                priorNoteHeader.setText("EARLIER NOTE  \u00B7  " + prior.get().day());
                priorNoteBody.setText(prior.get().reflection());
                setVisibleManaged(priorNoteBox, true);
            } else {
                setVisibleManaged(priorNoteBox, false);
            }

            lastSavedReflection = currentToday.entry().reflection();
            reflectionArea.setText(lastSavedReflection);
            saveStatusLabel.setText("");
            updateDecisionUi(currentToday.entry().outcome());
        } catch (DataAccessException e) {
            Dialogs.showError("Today error", "Could not load today\u2019s quote.", e);
        } finally {
            loading = false;
        }
    }

    /** Reloads when midnight passed while the app stayed open. */
    public void refreshIfDayChanged() {
        if (renderedDay == null || !renderedDay.equals(reviewService.today())) {
            flushReflection();
            refresh();
        }
    }

    /** Synchronously writes any pending reflection edits before switching views or exporting. */
    public void flushReflection() {
        autosaveDebounce.stop();
        if (loading || currentToday == null) {
            return;
        }
        String text = reflectionArea.getText() == null ? "" : reflectionArea.getText();
        if (text.equals(lastSavedReflection)) {
            return;
        }
        try {
            reviewService.saveReflection(text);
            lastSavedReflection = text;
            saveStatusLabel.setText(text.isBlank() ? "" : "Saved");
        } catch (DataAccessException e) {
            saveStatusLabel.setText("Could not save");
            Dialogs.showError("Reflection error", "Could not save your reflection.", e);
        }
    }

    @FXML
    private void handleDismissOnboarding() {
        try {
            settings.dismissOnboarding();
        } catch (DataAccessException e) {
            Dialogs.showError("Settings error", "Could not save preference.", e);
        }
        setVisibleManaged(onboardingBox, false);
    }

    @FXML
    private void handleAddFirstQuote() {
        if (onNewEntry != null) {
            onNewEntry.run();
        }
    }

    @FXML
    private void handleLoadStarterQuotes() {
        try {
            StarterQuotes.addMissing(AppContext.quotes());
            refresh();
        } catch (DataAccessException e) {
            Dialogs.showError("Starter quotes error", "Could not load starter quotes.", e);
        }
    }

    @FXML
    private void handleKeep() {
        toggleDecision(Outcome.KEPT);
    }

    @FXML
    private void handleRest() {
        toggleDecision(Outcome.RESTED);
    }

    @FXML
    private void handleMakeCard() {
        if (currentToday == null || onMakeCard == null) {
            return;
        }
        flushReflection();
        onMakeCard.accept(currentToday.quote());
    }

    private void toggleDecision(Outcome target) {
        if (currentToday == null) {
            return;
        }
        flushReflection();
        try {
            Outcome existing = currentToday.entry().outcome();
            if (existing == target) {
                currentToday = reviewService.clearDecision();
            } else {
                currentToday = target == Outcome.KEPT ? reviewService.keep() : reviewService.rest();
            }
            updateDecisionUi(currentToday.entry().outcome());
            updateStreak();
        } catch (DataAccessException e) {
            Dialogs.showError("Decision error", "Could not save your choice.", e);
        }
    }

    private void updateStreak() {
        int streak = reviewService.currentStreak();
        if (streak <= 0) {
            streakLabel.setText("");
        } else if (streak == 1) {
            streakLabel.setText("1 DAY");
        } else {
            streakLabel.setText(streak + " DAYS RUNNING");
        }
    }

    private void updateDecisionUi(Outcome outcome) {
        applyActiveStyle(keepButton, outcome == Outcome.KEPT);
        applyActiveStyle(restButton, outcome == Outcome.RESTED);
        footerLabel.setText(switch (outcome) {
            case KEPT -> "Kept \u2014 this passage will return when the time is right.";
            case RESTED -> "Resting \u2014 tucked away for a quiet season.";
            case null -> "Keep brings this passage back in time \u00B7 Rest sets it aside for a quiet stretch.";
        });
    }

    private static void applyActiveStyle(Button button, boolean active) {
        button.getStyleClass().removeAll("primary-btn", "secondary-btn");
        button.getStyleClass().add(active ? "primary-btn" : "secondary-btn");
    }

    private static void setVisibleManaged(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }
}
