package com.quoter.ui;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import com.quoter.AppContext;
import com.quoter.db.DataAccessException;
import com.quoter.model.LibrarySnapshot;
import com.quoter.model.Quote;
import com.quoter.service.AppSettings;
import com.quoter.service.BackupService.InvalidBackupException;
import com.quoter.service.MarkdownExporter;

import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;

public class MainController {

    private enum View {
        TODAY,
        LIBRARY,
        CARDS,
        EDITOR
    }

    @FXML private StackPane pageContainer;
    @FXML private Button todayTab;
    @FXML private Button libraryTab;
    @FXML private Button cardsTab;
    @FXML private MenuButton toolsMenu;

    private View activeView;
    private View returnView = View.TODAY;
    private TodayController activeTodayController;
    private TrayReminder trayReminder;

    @FXML
    public void initialize() {
        showToday();
    }

    public void setTrayReminder(TrayReminder trayReminder) {
        this.trayReminder = trayReminder;
    }

    public void onWindowFocused() {
        if (activeView == View.TODAY && activeTodayController != null) {
            activeTodayController.refreshIfDayChanged();
        }
    }

    public void flushActiveView() {
        if (activeTodayController != null) {
            activeTodayController.flushReflection();
        }
    }

    @FXML
    private void handleToday() {
        if (activeView == View.TODAY) {
            return;
        }
        showToday();
    }

    @FXML
    private void handleLibrary() {
        if (activeView == View.LIBRARY) {
            return;
        }
        showLibrary();
    }

    @FXML
    private void handleCards() {
        if (activeView == View.CARDS) {
            return;
        }
        showCards(null);
    }

    @FXML
    private void handleNewEntry() {
        if (activeView == View.EDITOR) {
            return;
        }
        showEditor(null);
    }

    public void showToday() {
        flushActiveView();
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/today.fxml"));
        Parent node = load(loader);
        if (loader.getController() instanceof TodayController controller) {
            activeTodayController = controller;
            controller.setOnNewEntry(() -> showEditor(null));
            controller.setOnMakeCard(this::showCards);
        } else {
            activeTodayController = null;
        }
        setMainView(View.TODAY, node);
    }

    public void showLibrary() {
        flushActiveView();
        activeTodayController = null;
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/library.fxml"));
        Parent node = load(loader);
        if (loader.getController() instanceof LibraryController controller) {
            controller.setOnEditQuote(this::showEditor);
            controller.setOnMakeCard(this::showCards);
        }
        setMainView(View.LIBRARY, node);
    }

    public void showCards(Quote quote) {
        flushActiveView();
        activeTodayController = null;
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/cards.fxml"));
        Parent node = load(loader);
        if (loader.getController() instanceof CardsController controller) {
            controller.setOnNewEntry(() -> showEditor(null));
            if (quote != null) {
                controller.selectQuote(quote);
            }
        }
        setMainView(View.CARDS, node);
    }

    public void showEditor(Quote quoteToEdit) {
        flushActiveView();
        activeTodayController = null;
        FXMLLoader loader = new FXMLLoader(getClass().getResource("/editor_view.fxml"));
        Parent node = load(loader);
        if (loader.getController() instanceof EditorController controller) {
            controller.setEditingQuote(quoteToEdit);
            controller.setOnCloseCallback(this::returnToMainView);
        }
        activeView = View.EDITOR;
        updateNavTabs();
        pageContainer.getChildren().setAll(node);
    }

    private void returnToMainView() {
        switch (returnView) {
            case LIBRARY -> showLibrary();
            case CARDS -> showCards(null);
            case TODAY, EDITOR -> showToday();
        }
    }

    private void setMainView(View view, Parent node) {
        activeView = view;
        returnView = view;
        updateNavTabs();
        pageContainer.getChildren().setAll(node);
    }

    private void updateNavTabs() {
        setTabActive(todayTab, activeView == View.TODAY);
        setTabActive(libraryTab, activeView == View.LIBRARY);
        setTabActive(cardsTab, activeView == View.CARDS);
    }

    private static void setTabActive(Button tab, boolean active) {
        if (tab == null) {
            return;
        }
        tab.getStyleClass().remove("nav-tab-active");
        if (active) {
            tab.getStyleClass().add("nav-tab-active");
        }
    }

    // ----- Tools menu actions -----------------------------------------------

    @FXML
    private void handleReminderSettings() {
        AppSettings settings = AppContext.settings();
        boolean currentEnabled = settings.reminderEnabled();
        LocalTime currentTime = settings.reminderTime();

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Daily reminder");
        dialog.setHeaderText(null);
        applyStylesheet(dialog.getDialogPane());
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        CheckBox enabledCheck = new CheckBox("Remind me daily when Quoter is in the tray");
        enabledCheck.setSelected(currentEnabled);

        Spinner<Integer> hourSpinner = twoDigitSpinner(0, 23, currentTime.getHour());
        Spinner<Integer> minuteSpinner = twoDigitSpinner(0, 59, currentTime.getMinute());
        hourSpinner.disableProperty().bind(enabledCheck.selectedProperty().not());
        minuteSpinner.disableProperty().bind(enabledCheck.selectedProperty().not());

        HBox timeRow = new HBox(8, new Label("Time:"), hourSpinner, new Label(":"), minuteSpinner);
        timeRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        VBox content = new VBox(12, enabledCheck, timeRow);
        content.setPadding(new Insets(12, 8, 8, 8));
        if (!TrayReminder.isTraySupported()) {
            Label warning = new Label("System tray notifications are not supported in this desktop session.");
            warning.getStyleClass().add("muted-note");
            warning.setWrapText(true);
            content.getChildren().add(warning);
        } else {
            Label hint = new Label("Closing the window keeps Quoter quietly in the tray; Quit from the tray menu to exit.");
            hint.getStyleClass().add("muted-note");
            hint.setWrapText(true);
            content.getChildren().add(hint);
        }
        dialog.getDialogPane().setContent(content);

        dialog.showAndWait().filter(ButtonType.OK::equals).ifPresent(ignored -> {
            try {
                settings.setReminderEnabled(enabledCheck.isSelected());
                settings.setReminderTime(LocalTime.of(hourSpinner.getValue(), minuteSpinner.getValue()));
                if (trayReminder != null) {
                    trayReminder.applySettings();
                }
            } catch (DataAccessException e) {
                Dialogs.showError("Reminder error", "Could not save reminder settings.", e);
            }
        });
    }

    @FXML
    private void handlePrintSheet() {
        flushActiveView();
        List<Quote> all;
        List<Integer> keptIds;
        try {
            all = AppContext.quotes().getAll().reversed();
            keptIds = AppContext.reviews().keptQuoteIds();
        } catch (DataAccessException e) {
            Dialogs.showError("Print error", "Could not load quotes for printing.", e);
            return;
        }
        if (all.isEmpty()) {
            Dialogs.showInfo("Print quote sheet", "Your library is empty.");
            return;
        }

        List<Quote> selection = all;
        if (!keptIds.isEmpty() && keptIds.size() < all.size()) {
            Set<Integer> keptSet = keptIds.stream().collect(Collectors.toSet());
            ButtonType keptButton = new ButtonType("Kept quotes (" + keptIds.size() + ")");
            ButtonType allButton = new ButtonType("All quotes (" + all.size() + ")");
            Alert choice = new Alert(Alert.AlertType.CONFIRMATION,
                    "Which quotes would you like on the printed sheet?",
                    keptButton, allButton, ButtonType.CANCEL);
            choice.setTitle("Print quote sheet");
            choice.setHeaderText(null);
            applyStylesheet(choice.getDialogPane());
            Optional<ButtonType> response = choice.showAndWait();
            if (response.isEmpty() || response.get().getButtonData() == ButtonBar.ButtonData.CANCEL_CLOSE
                    || ButtonType.CANCEL.equals(response.get())) {
                return;
            }
            if (keptButton.equals(response.get())) {
                selection = all.stream().filter(q -> keptSet.contains(q.id())).toList();
            }
        }
        PrintSheet.print(window(), selection);
    }

    @FXML
    private void handleExportMarkdown() {
        flushActiveView();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Library as Markdown");
        chooser.getExtensionFilters().setAll(new FileChooser.ExtensionFilter("Markdown (*.md)", "*.md"));
        LocalDate today = LocalDate.now(AppContext.clock());
        chooser.setInitialFileName("quoter-" + today + ".md");
        initialExportDirectory().ifPresent(chooser::setInitialDirectory);

        File chosen = chooser.showSaveDialog(window());
        if (chosen == null) {
            return;
        }
        Path target = ensureExtension(chosen.toPath(), ".md");
        try {
            String markdown = MarkdownExporter.render(
                    AppContext.quotes().getAll(),
                    AppContext.dailyLog().findAll(),
                    today);
            Files.writeString(target, markdown, StandardCharsets.UTF_8);
            rememberExportDirectory(target);
            Dialogs.showInfo("Markdown exported", "Saved your library and reflections to " + target.getFileName() + ".");
        } catch (IOException | DataAccessException e) {
            Dialogs.showError("Export failed", "Could not export Markdown.", e);
        }
    }

    @FXML
    private void handleBackupJson() {
        flushActiveView();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Back Up Quoter Library");
        chooser.getExtensionFilters().setAll(new FileChooser.ExtensionFilter("Quoter backup (*.json)", "*.json"));
        LocalDate today = LocalDate.now(AppContext.clock());
        chooser.setInitialFileName("quoter-backup-" + today + ".json");
        initialExportDirectory().ifPresent(chooser::setInitialDirectory);

        File chosen = chooser.showSaveDialog(window());
        if (chosen == null) {
            return;
        }
        Path target = ensureExtension(chosen.toPath(), ".json");
        try {
            AppContext.backupService().exportTo(target);
            rememberExportDirectory(target);
            Dialogs.showInfo("Backup saved", "Saved backup to " + target.getFileName() + ".");
        } catch (IOException | DataAccessException e) {
            Dialogs.showError("Backup failed", "Could not write the backup file.", e);
        }
    }

    @FXML
    private void handleRestoreJson() {
        flushActiveView();
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Restore Quoter Backup");
        chooser.getExtensionFilters().setAll(new FileChooser.ExtensionFilter("Quoter backup (*.json)", "*.json"));
        initialExportDirectory().ifPresent(chooser::setInitialDirectory);

        File chosen = chooser.showOpenDialog(window());
        if (chosen == null) {
            return;
        }
        Path source = chosen.toPath();
        LibrarySnapshot snapshot;
        try {
            snapshot = AppContext.backupService().read(source);
        } catch (IOException | InvalidBackupException e) {
            Dialogs.showError("Invalid backup", "Could not read backup file: " + e.getMessage(), e);
            return;
        }

        String summary = "Replace your current library with "
                + snapshot.quotes().size() + " quotes and "
                + snapshot.dailyLog().size() + " daily entries?";
        if (!Dialogs.confirm("Restore from backup", summary)) {
            return;
        }

        try {
            AppContext.backupService().restore(snapshot);
            rememberExportDirectory(source);
            if (trayReminder != null) {
                trayReminder.applySettings();
            }
            returnToMainView();
            Dialogs.showInfo("Backup restored", "Restored " + snapshot.quotes().size() + " quotes.");
        } catch (DataAccessException e) {
            Dialogs.showError("Restore failed", "Could not restore the backup.", e);
        }
    }

    // ----- helpers ----------------------------------------------------------

    private Window window() {
        return pageContainer.getScene() == null ? null : pageContainer.getScene().getWindow();
    }

    private Optional<File> initialExportDirectory() {
        return AppContext.settings().exportDirectory()
                .map(Path::of)
                .filter(Files::isDirectory)
                .map(Path::toFile)
                .or(() -> Optional.of(new File(System.getProperty("user.home"))));
    }

    private void rememberExportDirectory(Path file) {
        if (file.getParent() != null) {
            AppContext.settings().setExportDirectory(file.getParent().toString());
        }
    }

    private static Path ensureExtension(Path path, String extension) {
        String name = path.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(extension)) {
            return path;
        }
        return path.resolveSibling(name + extension);
    }

    private static Spinner<Integer> twoDigitSpinner(int min, int max, int initial) {
        SpinnerValueFactory.IntegerSpinnerValueFactory factory =
                new SpinnerValueFactory.IntegerSpinnerValueFactory(min, max, initial);
        factory.setWrapAround(true);
        factory.setConverter(new StringConverter<>() {
            @Override
            public String toString(Integer value) {
                return value == null ? "00" : String.format("%02d", value);
            }

            @Override
            public Integer fromString(String text) {
                try {
                    return Math.max(min, Math.min(max, Integer.parseInt(text.trim())));
                } catch (NumberFormatException e) {
                    return initial;
                }
            }
        });
        Spinner<Integer> spinner = new Spinner<>(factory);
        spinner.setPrefWidth(72);
        spinner.setEditable(true);
        return spinner;
    }

    private static void applyStylesheet(javafx.scene.control.DialogPane pane) {
        URL stylesheet = MainController.class.getResource("/styles.css");
        if (stylesheet != null) {
            pane.getStylesheets().add(stylesheet.toExternalForm());
        }
    }

    private Parent load(FXMLLoader loader) {
        try {
            return loader.load();
        } catch (IOException e) {
            Dialogs.showError("View error", "Could not load view " + loader.getLocation(), e);
            return new StackPane();
        }
    }
}
