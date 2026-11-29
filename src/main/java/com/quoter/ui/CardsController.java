package com.quoter.ui;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.quoter.AppContext;
import com.quoter.card.CardLayout;
import com.quoter.card.CardPreset;
import com.quoter.card.CardRenderer;
import com.quoter.card.CardSize;
import com.quoter.card.CardSpec;
import com.quoter.dao.QuoteDao;
import com.quoter.db.DataAccessException;
import com.quoter.model.Quote;
import com.quoter.service.AppSettings;
import com.quoter.service.ReviewService;
import com.quoter.service.ReviewService.Today;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Window;

/**
 * Interactive Card Press: live preview of presets, layouts, and sizes,
 * remembering the user's last style and exporting crisp 1x/2x PNGs.
 */
public class CardsController {

    private final QuoteDao quoteDao = AppContext.quotes();
    private final ReviewService reviewService = AppContext.reviewService();
    private final AppSettings settings = AppContext.settings();

    @FXML private StackPane previewWell;
    @FXML private ImageView previewImage;
    @FXML private VBox emptyOverlay;
    @FXML private ComboBox<Quote> quotePicker;
    @FXML private ComboBox<CardPreset> presetPicker;
    @FXML private ComboBox<CardLayout> layoutPicker;
    @FXML private ComboBox<CardSize> sizePicker;
    @FXML private ComboBox<Integer> scalePicker;
    @FXML private Button exportButton;
    @FXML private Label statusLabel;

    private Runnable onNewEntry;
    private boolean loading;

    @FXML
    public void initialize() {
        loading = true;
        try {
            configureQuotePicker();
            presetPicker.getItems().setAll(CardPreset.ALL);
            layoutPicker.getItems().setAll(CardLayout.values());
            sizePicker.getItems().setAll(CardSize.values());
            scalePicker.getItems().setAll(1, 2);

            restoreStylePreferences();
            configureScaleCells();
            loadQuotes();
        } finally {
            loading = false;
        }

        previewWell.widthProperty().addListener((obs, oldVal, newVal) -> updatePreviewFit());
        previewWell.heightProperty().addListener((obs, oldVal, newVal) -> updatePreviewFit());

        quotePicker.valueProperty().addListener((obs, oldVal, newVal) -> onSelectionChanged(false));
        presetPicker.valueProperty().addListener((obs, oldVal, newVal) -> onSelectionChanged(true));
        layoutPicker.valueProperty().addListener((obs, oldVal, newVal) -> onSelectionChanged(true));
        sizePicker.valueProperty().addListener((obs, oldVal, newVal) -> {
            configureScaleCells();
            onSelectionChanged(true);
        });
        scalePicker.valueProperty().addListener((obs, oldVal, newVal) -> onSelectionChanged(true));

        updatePreviewFit();
        updatePreview();
    }

    public void setOnNewEntry(Runnable onNewEntry) {
        this.onNewEntry = onNewEntry;
    }

    public void selectQuote(Quote quote) {
        if (quote == null) {
            return;
        }
        for (Quote item : quotePicker.getItems()) {
            if (item.id() == quote.id()) {
                quotePicker.setValue(item);
                return;
            }
        }
    }

    private void configureQuotePicker() {
        quotePicker.setCellFactory(list -> new QuoteListCell());
        quotePicker.setButtonCell(new QuoteListCell());
    }

    private void configureScaleCells() {
        scalePicker.setCellFactory(list -> new ScaleListCell(selectedSize()));
        scalePicker.setButtonCell(new ScaleListCell(selectedSize()));
    }

    private void restoreStylePreferences() {
        CardPreset preset = settings.cardPreset()
                .flatMap(CardPreset::byId)
                .orElse(CardPreset.defaultPreset());
        CardLayout layout = settings.cardLayout()
                .flatMap(value -> parseEnum(CardLayout.class, value))
                .orElse(CardLayout.CENTERED);
        CardSize size = settings.cardSize()
                .flatMap(value -> parseEnum(CardSize.class, value))
                .orElse(CardSize.PORTRAIT);
        int scale = settings.cardScale() >= 2 ? 2 : 1;

        presetPicker.setValue(preset);
        layoutPicker.setValue(layout);
        sizePicker.setValue(size);
        scalePicker.setValue(scale);
    }

    private void loadQuotes() {
        try {
            List<Quote> quotes = quoteDao.getAll();
            quotePicker.getItems().setAll(quotes);
            if (!quotes.isEmpty()) {
                Optional<Quote> todaysQuote = reviewService.todaysQuote().map(Today::quote);
                if (todaysQuote.isPresent()) {
                    selectQuote(todaysQuote.get());
                }
                if (quotePicker.getValue() == null) {
                    quotePicker.setValue(quotes.getFirst());
                }
            }
        } catch (DataAccessException e) {
            Dialogs.showError("Cards error", "Could not load quotes for cards.", e);
        }
    }

    private void onSelectionChanged(boolean saveStyle) {
        if (loading) {
            return;
        }
        if (saveStyle) {
            saveStylePreferences();
        }
        statusLabel.setText("");
        updatePreview();
    }

    private void saveStylePreferences() {
        try {
            settings.rememberCardStyle(
                    selectedPreset().id(),
                    selectedLayout().name(),
                    selectedSize().name(),
                    selectedScale());
        } catch (DataAccessException e) {
            Dialogs.showError("Settings error", "Could not remember card style.", e);
        }
    }

    private void updatePreviewFit() {
        double width = Math.max(120, previewWell.getWidth() - 48);
        double height = Math.max(120, previewWell.getHeight() - 48);
        previewImage.setFitWidth(width);
        previewImage.setFitHeight(height);
    }

    private void updatePreview() {
        Quote quote = quotePicker.getValue();
        boolean hasQuote = quote != null;
        emptyOverlay.setVisible(!hasQuote);
        emptyOverlay.setManaged(!hasQuote);
        previewImage.setVisible(hasQuote);
        exportButton.setDisable(!hasQuote);

        if (!hasQuote) {
            previewImage.setImage(null);
            return;
        }
        previewImage.setImage(CardRenderer.render(currentSpec(quote), 1));
    }

    @FXML
    private void handleNewEntry() {
        if (onNewEntry != null) {
            onNewEntry.run();
        }
    }

    @FXML
    private void handleExportPng() {
        Quote quote = quotePicker.getValue();
        if (quote == null) {
            return;
        }
        CardSpec spec = currentSpec(quote);
        int scale = selectedScale();
        int outW = spec.size().width() * scale;
        int outH = spec.size().height() * scale;

        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export Card PNG");
        chooser.getExtensionFilters().setAll(new FileChooser.ExtensionFilter("PNG image (*.png)", "*.png"));
        chooser.setInitialFileName("quoter-" + authorSlug(quote) + "-" + outW + "x" + outH + ".png");
        initialDirectory().ifPresent(chooser::setInitialDirectory);

        Window owner = exportButton.getScene() == null ? null : exportButton.getScene().getWindow();
        File chosen = chooser.showSaveDialog(owner);
        if (chosen == null) {
            return;
        }
        Path target = ensureExtension(chosen.toPath(), ".png");
        try {
            CardRenderer.exportPng(spec, scale, target);
            if (target.getParent() != null) {
                settings.setExportDirectory(target.getParent().toString());
            }
            statusLabel.setText("Saved " + target.getFileName() + " (" + outW + "\u00D7" + outH + ")");
        } catch (IOException | DataAccessException e) {
            Dialogs.showError("Export failed", "Could not write the card PNG.", e);
        }
    }

    private CardSpec currentSpec(Quote quote) {
        return CardSpec.of(quote, selectedPreset(), selectedLayout(), selectedSize());
    }

    private CardPreset selectedPreset() {
        return presetPicker.getValue() == null ? CardPreset.defaultPreset() : presetPicker.getValue();
    }

    private CardLayout selectedLayout() {
        return layoutPicker.getValue() == null ? CardLayout.CENTERED : layoutPicker.getValue();
    }

    private CardSize selectedSize() {
        return sizePicker.getValue() == null ? CardSize.PORTRAIT : sizePicker.getValue();
    }

    private int selectedScale() {
        Integer value = scalePicker.getValue();
        return value == null ? 1 : Math.max(1, value);
    }

    private Optional<File> initialDirectory() {
        return settings.exportDirectory()
                .map(Path::of)
                .filter(Files::isDirectory)
                .map(Path::toFile)
                .or(() -> Optional.of(new File(System.getProperty("user.home"))));
    }

    private static Path ensureExtension(Path path, String extension) {
        String name = path.getFileName().toString();
        if (name.toLowerCase(Locale.ROOT).endsWith(extension)) {
            return path;
        }
        return path.resolveSibling(name + extension);
    }

    private static String authorSlug(Quote quote) {
        String source = quote.hasKnownAuthor() ? quote.author() : "quote";
        String slug = source.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-|-$", "");
        return slug.isEmpty() ? "quote" : slug;
    }

    private static <E extends Enum<E>> Optional<E> parseEnum(Class<E> type, String name) {
        try {
            return Optional.of(Enum.valueOf(type, name));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static final class QuoteListCell extends ListCell<Quote> {
        @Override
        protected void updateItem(Quote item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setText(null);
                return;
            }
            String text = item.quote().strip().replaceAll("\\s+", " ");
            if (text.length() > 44) {
                text = text.substring(0, 43) + "\u2026";
            }
            setText(item.hasKnownAuthor() ? text + " \u2014 " + item.author() : text);
        }
    }

    private static final class ScaleListCell extends ListCell<Integer> {
        private final CardSize size;

        ScaleListCell(CardSize size) {
            this.size = size;
        }

        @Override
        protected void updateItem(Integer scale, boolean empty) {
            super.updateItem(scale, empty);
            if (empty || scale == null) {
                setText(null);
                return;
            }
            int w = size.width() * scale;
            int h = size.height() * scale;
            String label = scale == 1 ? "Standard 1\u00D7" : "High-res " + scale + "\u00D7";
            setText(label + " (" + w + "\u00D7" + h + ")");
        }
    }
}
