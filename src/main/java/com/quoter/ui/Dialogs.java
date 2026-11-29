package com.quoter.ui;

import java.net.URL;
import java.util.logging.Level;
import java.util.logging.Logger;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

/** Logs an error and shows modal dialogs styled consistently with the app. */
public final class Dialogs {

    private static final Logger LOG = Logger.getLogger(Dialogs.class.getName());

    private Dialogs() {
    }

    public static void showError(String title, String message, Throwable error) {
        LOG.log(Level.SEVERE, message, error);
        Alert alert = createAlert(Alert.AlertType.ERROR, title, message, ButtonType.OK);
        alert.showAndWait();
    }

    public static void showInfo(String title, String message) {
        Alert alert = createAlert(Alert.AlertType.INFORMATION, title, message, ButtonType.OK);
        alert.showAndWait();
    }

    public static boolean confirm(String title, String message) {
        Alert alert = createAlert(Alert.AlertType.CONFIRMATION, title, message, ButtonType.YES, ButtonType.NO);
        return alert.showAndWait().filter(ButtonType.YES::equals).isPresent();
    }

    private static Alert createAlert(Alert.AlertType type, String title, String message, ButtonType... buttons) {
        Alert alert = new Alert(type, message, buttons);
        alert.setTitle(title);
        alert.setHeaderText(null);
        URL stylesheet = Dialogs.class.getResource("/styles.css");
        if (stylesheet != null) {
            alert.getDialogPane().getStylesheets().add(stylesheet.toExternalForm());
        }
        return alert;
    }
}
