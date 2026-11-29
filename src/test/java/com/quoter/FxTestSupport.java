package com.quoter;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javafx.application.Platform;

/** Starts the JavaFX toolkit once for tests that need Font, Snapshot, or FXML. */
public final class FxTestSupport {

    private static volatile boolean started;

    private FxTestSupport() {
    }

    public static synchronized void initToolkit() {
        if (started) {
            return;
        }
        CompletableFuture<Void> ready = new CompletableFuture<>();
        try {
            Platform.startup(() -> {
                Platform.setImplicitExit(false);
                ready.complete(null);
            });
            ready.get(15, TimeUnit.SECONDS);
        } catch (IllegalStateException alreadyStarted) {
            Platform.setImplicitExit(false);
        } catch (Exception e) {
            throw new RuntimeException("Failed to start JavaFX toolkit for tests", e);
        }
        started = true;
    }

    public static <T> T runOnFxThread(Callable<T> task) {
        initToolkit();
        if (Platform.isFxApplicationThread()) {
            try {
                return task.call();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        CompletableFuture<T> future = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                future.complete(task.call());
            } catch (Throwable t) {
                future.completeExceptionally(t);
            }
        });
        try {
            return future.get(20, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new RuntimeException("JavaFX task failed", e);
        }
    }
}
