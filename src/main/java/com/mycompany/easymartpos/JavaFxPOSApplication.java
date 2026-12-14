package com.mycompany.easymartpos;

import com.mycompany.easymartpos.fx.FxRouter;
import com.mycompany.easymartpos.fx.LoginMode;
import com.mycompany.easymartpos.service.UserAccounts;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.stage.Stage;

public final class JavaFxPOSApplication extends Application {
    private static final Logger LOGGER = Logger.getLogger(JavaFxPOSApplication.class.getName());

    @Override
    public void start(Stage primaryStage) {
        FxRouter.initialize(primaryStage);
        if (EmbeddedDatabase.isAvailable()) {
            if (!EmbeddedDatabase.acquireSingleInstance()) {
                FxRouter.showStartupError(new IllegalStateException(
                        "Ushantha Super Mart is already running on this computer."));
                return;
            }
            FxRouter.showSplash("Starting the local database...");
            startEmbeddedDatabase();
        } else {
            prepareSignIn();
        }
    }

    @Override
    public void stop() {
        LOGGER.fine("JavaFX application shutdown requested.");
    }

    public static void main(String[] args) {
        launch(args);
    }

    private void startEmbeddedDatabase() {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                EmbeddedDatabase.start(message -> Platform.runLater(() -> FxRouter.updateSplash(message)));
                return null;
            }
        };
        task.setOnSucceeded(event -> prepareSignIn());
        task.setOnFailed(event -> FxRouter.showStartupError(task.getException()));
        Thread worker = new Thread(task, "ushantham-javafx-database-startup");
        worker.setDaemon(true);
        worker.start();
    }

    private void prepareSignIn() {
        FxRouter.showSplash("Preparing sign-in...");
        Task<LoginMode> task = new Task<>() {
            @Override
            protected LoginMode call() throws Exception {
                UserAccounts accounts = new UserAccounts();
                if (accounts.needsSetup()) {
                    return LoginMode.FIRST_ADMIN;
                }
                if (accounts.needsLegacyAdminReset()) {
                    return LoginMode.RESET_LEGACY_ADMIN;
                }
                accounts.upgradeLegacyPasswords();
                return LoginMode.SIGN_IN;
            }
        };
        task.setOnSucceeded(event -> FxRouter.showLogin(task.getValue()));
        task.setOnFailed(event -> {
            LOGGER.log(Level.SEVERE, "Account preparation failed.", task.getException());
            FxRouter.showStartupError(task.getException());
        });
        Thread worker = new Thread(task, "ushantham-javafx-account-startup");
        worker.setDaemon(true);
        worker.start();
    }
}
