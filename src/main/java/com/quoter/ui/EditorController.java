package com.quoter.ui;

import com.quoter.AppContext;
import com.quoter.dao.QuoteDao;
import com.quoter.db.DataAccessException;
import com.quoter.model.Quote;

import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;

public class EditorController {

    private final QuoteDao quoteDao = AppContext.quotes();

    @FXML private Label headingLabel;
    @FXML private TextArea quoteInput;
    @FXML private TextField bookInput;
    @FXML private TextField authorInput;
    @FXML private ComboBox<String> categoryInput;
    @FXML private Button saveButton;

    private Runnable onCloseCallback;
    private Quote editingQuote;

    @FXML
    public void initialize() {
        categoryInput.setEditable(true);
        try {
            categoryInput.getItems().setAll(quoteDao.distinctCategories());
        } catch (DataAccessException e) {
            Dialogs.showError("Categories error", "Could not load categories.", e);
        }
    }

    public void setOnCloseCallback(Runnable onCloseCallback) {
        this.onCloseCallback = onCloseCallback;
    }

    public void setEditingQuote(Quote quote) {
        this.editingQuote = quote;
        if (quote == null) {
            headingLabel.setText("New Entry");
            saveButton.setText("Save to Library");
            return;
        }
        headingLabel.setText("Edit Entry");
        saveButton.setText("Save changes");
        quoteInput.setText(quote.quote());
        bookInput.setText(Quote.UNKNOWN_BOOK.equals(quote.book()) ? "" : quote.book());
        authorInput.setText(Quote.UNKNOWN_AUTHOR.equals(quote.author()) ? "" : quote.author());
        categoryInput.getEditor().setText(quote.category());
    }

    @FXML
    private void handleSave() {
        String quoteText = trimmed(quoteInput.getText());
        if (quoteText.isEmpty()) {
            quoteInput.requestFocus();
            return;
        }

        String bookText = defaultIfBlank(trimmed(bookInput.getText()), Quote.UNKNOWN_BOOK);
        String authorText = defaultIfBlank(trimmed(authorInput.getText()), Quote.UNKNOWN_AUTHOR);
        String categoryText = defaultIfBlank(trimmed(categoryInput.getEditor().getText()), Quote.DEFAULT_CATEGORY);

        try {
            if (editingQuote == null) {
                quoteDao.insert(new Quote(bookText, quoteText, authorText, categoryText));
            } else {
                quoteDao.update(new Quote(editingQuote.id(), bookText, quoteText, authorText, categoryText,
                        editingQuote.createdAt()));
            }
            triggerClose();
        } catch (DataAccessException e) {
            Dialogs.showError("Save failed", "Could not save the quote.", e);
        }
    }

    @FXML
    private void handleCancel() {
        triggerClose();
    }

    private void triggerClose() {
        if (onCloseCallback != null) {
            onCloseCallback.run();
        }
    }

    private static String trimmed(String value) {
        return value == null ? "" : value.trim();
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value.isEmpty() ? fallback : value;
    }
}
