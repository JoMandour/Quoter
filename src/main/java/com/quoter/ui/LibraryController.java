package com.quoter.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import com.quoter.AppContext;
import com.quoter.dao.QuoteDao;
import com.quoter.db.DataAccessException;
import com.quoter.model.Quote;

import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

public class LibraryController {

    private static final String ALL_CATEGORIES = "All Categories";
    private static final double CARD_WIDTH = 290;

    private final QuoteDao quoteDao = AppContext.quotes();

    @FXML private TextField searchField;
    @FXML private ComboBox<String> categoryFilter;
    @FXML private Label countLabel;
    @FXML private Pane quotesContainer;

    private List<Quote> allQuotes = new ArrayList<>();
    private Consumer<Quote> onEditQuote;
    private Consumer<Quote> onMakeCard;

    @FXML
    public void initialize() {
        loadQuotes();

        searchField.textProperty().addListener((obs, oldVal, newVal) -> applyFilters());
        categoryFilter.valueProperty().addListener((obs, oldVal, newVal) -> applyFilters());

        renderQuotes(allQuotes);
    }

    public void setOnEditQuote(Consumer<Quote> onEditQuote) {
        this.onEditQuote = onEditQuote;
    }

    public void setOnMakeCard(Consumer<Quote> onMakeCard) {
        this.onMakeCard = onMakeCard;
    }

    private void loadQuotes() {
        categoryFilter.getItems().setAll(ALL_CATEGORIES);
        categoryFilter.setValue(ALL_CATEGORIES);

        try {
            allQuotes = quoteDao.getAll();
            categoryFilter.getItems().addAll(quoteDao.distinctCategories());
        } catch (DataAccessException e) {
            allQuotes = new ArrayList<>();
            Dialogs.showError("Library error", "Could not load your quotes.", e);
        }
    }

    private void applyFilters() {
        String query = searchField.getText() == null
                ? ""
                : searchField.getText().trim().toLowerCase(Locale.ROOT);
        String selectedCategory = categoryFilter.getValue();

        List<Quote> filtered = allQuotes.stream()
                .filter(quote -> matchesCategory(quote, selectedCategory))
                .filter(quote -> matchesQuery(quote, query))
                .toList();

        renderQuotes(filtered);
    }

    private static boolean matchesCategory(Quote quote, String selectedCategory) {
        return selectedCategory == null
                || ALL_CATEGORIES.equals(selectedCategory)
                || quote.category().equalsIgnoreCase(selectedCategory);
    }

    private static boolean matchesQuery(Quote quote, String query) {
        if (query.isEmpty()) {
            return true;
        }
        return quote.quote().toLowerCase(Locale.ROOT).contains(query)
                || quote.author().toLowerCase(Locale.ROOT).contains(query)
                || quote.book().toLowerCase(Locale.ROOT).contains(query)
                || quote.category().toLowerCase(Locale.ROOT).contains(query);
    }

    private void renderQuotes(List<Quote> quotes) {
        quotesContainer.getChildren().clear();
        updateCount(quotes.size());
        if (quotes.isEmpty()) {
            Label empty = new Label(allQuotes.isEmpty()
                    ? "No quotes yet. Use New entry above or visit Today to load starter quotes."
                    : "No quotes match the current filter.");
            empty.getStyleClass().add("muted-note");
            empty.setWrapText(true);
            quotesContainer.getChildren().add(empty);
            return;
        }
        for (Quote quote : quotes) {
            quotesContainer.getChildren().add(createQuoteCard(quote));
        }
    }

    private void updateCount(int shown) {
        if (countLabel == null) {
            return;
        }
        if (allQuotes.isEmpty()) {
            countLabel.setText("");
        } else if (shown == allQuotes.size()) {
            countLabel.setText(shown + (shown == 1 ? " quote" : " quotes"));
        } else {
            countLabel.setText(shown + " of " + allQuotes.size());
        }
    }

    private VBox createQuoteCard(Quote quote) {
        double innerWidth = CARD_WIDTH - 32;

        VBox card = new VBox(10);
        card.getStyleClass().add("quote-card");
        card.setPrefWidth(CARD_WIDTH);
        card.setMaxWidth(CARD_WIDTH);
        card.setMinHeight(Region.USE_PREF_SIZE);
        card.setPadding(new Insets(16));

        Label quoteLabel = new Label("\u201C" + quote.quote() + "\u201D");
        quoteLabel.getStyleClass().add("quote-card-text");
        quoteLabel.setWrapText(true);
        quoteLabel.setPrefWidth(innerWidth);
        quoteLabel.setMaxWidth(innerWidth);
        quoteLabel.setMinHeight(Region.USE_PREF_SIZE);

        Label categoryLabel = new Label(quote.category().isBlank() ? "" : quote.category());
        categoryLabel.getStyleClass().add("muted-note");
        categoryLabel.setMinWidth(0);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button cardButton = new Button("Card");
        cardButton.getStyleClass().add("card-action-btn");
        cardButton.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        cardButton.setOnAction(event -> {
            if (onMakeCard != null) {
                onMakeCard.accept(quote);
            }
        });

        Button editButton = new Button("Edit");
        editButton.getStyleClass().add("card-action-btn");
        editButton.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        editButton.setOnAction(event -> {
            if (onEditQuote != null) {
                onEditQuote.accept(quote);
            }
        });

        Button deleteButton = new Button("\u00D7");
        deleteButton.getStyleClass().add("delete-btn");
        deleteButton.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        deleteButton.setOnAction(event -> handleDelete(quote));

        HBox footer = new HBox(4, categoryLabel, spacer, cardButton, editButton, deleteButton);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setMinHeight(Region.USE_PREF_SIZE);

        card.getChildren().add(quoteLabel);
        if (!quote.attribution().isBlank()) {
            Label attributionLabel = new Label("\u2014 " + quote.attribution());
            attributionLabel.getStyleClass().add("quote-card-meta");
            attributionLabel.setWrapText(true);
            attributionLabel.setPrefWidth(innerWidth);
            attributionLabel.setMaxWidth(innerWidth);
            attributionLabel.setMinHeight(Region.USE_PREF_SIZE);
            card.getChildren().add(attributionLabel);
        }
        card.getChildren().add(footer);
        return card;
    }

    private void handleDelete(Quote quote) {
        if (!Dialogs.confirm("Delete Quote", "Delete this quote permanently?")) {
            return;
        }
        try {
            if (quoteDao.delete(quote.id())) {
                allQuotes.removeIf(item -> item.id() == quote.id());
                applyFilters();
            }
        } catch (DataAccessException e) {
            Dialogs.showError("Delete failed", "Could not delete the quote.", e);
        }
    }
}
