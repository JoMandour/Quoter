package com.quoter;

import com.quoter.db.DataAccessException;
import com.quoter.fonts.BundledFonts;
import com.quoter.ui.Dialogs;
import com.quoter.ui.MainController;
import com.quoter.ui.TrayReminder;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Stage;

public class QuoterApp extends Application {

    private TrayReminder trayReminder;
    private MainController mainController;

    @Override
    public void start(Stage stage) throws Exception {
        BundledFonts.loadAll();
        try {
            AppContext.initDatabase();
        } catch (DataAccessException e) {
            Dialogs.showError("Database error", "Could not initialise the quote database.", e);
            return;
        }

        FXMLLoader loader = new FXMLLoader(getClass().getResource("/main_shell.fxml"));
        Parent root = loader.load();
        mainController = loader.getController();

        Scene scene = new Scene(root, 980, 680);
        scene.getStylesheets().add(getClass().getResource("/styles.css").toExternalForm());

        stage.setTitle("Quoter");
        stage.setMinWidth(820);
        stage.setMinHeight(560);
        stage.getIcons().add(new Image(getClass().getResourceAsStream("/icon.png")));
        stage.setScene(scene);

        trayReminder = new TrayReminder(
                AppContext.settings(),
                AppContext.reviewService(),
                AppContext.clock(),
                () -> {
                    stage.show();
                    stage.setIconified(false);
                    stage.toFront();
                    mainController.showToday();
                },
                () -> {
                    mainController.flushActiveView();
                    trayReminder.stop();
                    Platform.setImplicitExit(true);
                    Platform.exit();
                });
        mainController.setTrayReminder(trayReminder);
        trayReminder.applySettings();

        stage.setOnCloseRequest(event -> {
            mainController.flushActiveView();
            if (trayReminder.isKeepingAppInTray()) {
                event.consume();
                stage.hide();
            } else {
                trayReminder.stop();
            }
        });

        stage.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (isFocused) {
                mainController.onWindowFocused();
            }
        });

        stage.show();
    }

    @Override
    public void stop() {
        if (mainController != null) {
            mainController.flushActiveView();
        }
        if (trayReminder != null) {
            trayReminder.stop();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
