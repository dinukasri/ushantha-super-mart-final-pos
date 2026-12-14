package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.service.Session;
import com.mycompany.easymartpos.service.UserAccounts;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

public final class LoginController {
    private static final Logger LOGGER = Logger.getLogger(LoginController.class.getName());
    private static final String LEGACY_ADMIN = "usupermart";

    @FXML private Label title;
    @FXML private Label subtitle;
    @FXML private Label usernameLabel;
    @FXML private Label passwordLabel;
    @FXML private Label confirmPasswordLabel;
    @FXML private Label message;
    @FXML private Label tagline;
    @FXML private Label authorized;
    @FXML private TextField username;
    @FXML private PasswordField password;
    @FXML private PasswordField confirmation;
    @FXML private Button submit;
    @FXML private Label storeName;
    @FXML private Label systemName;

    private LoginMode mode = LoginMode.SIGN_IN;

    @FXML
    private void initialize() {
        renderText();
    }

    public void configure(LoginMode loginMode) {
        mode = loginMode;
        if (mode == LoginMode.RESET_LEGACY_ADMIN) {
            username.setText(LEGACY_ADMIN);
            username.setDisable(true);
        }
        confirmation.setManaged(mode != LoginMode.SIGN_IN);
        confirmation.setVisible(mode != LoginMode.SIGN_IN);
        confirmPasswordLabel.setManaged(mode != LoginMode.SIGN_IN);
        confirmPasswordLabel.setVisible(mode != LoginMode.SIGN_IN);
        renderText();
    }

    @FXML
    private void submit() {
        LOGGER.info("Login submit action received.");
        String enteredUsername = username.getText().trim();
        char[] enteredPassword = password.getText().toCharArray();
        char[] confirmedPassword = confirmation.getText().toCharArray();
        if (mode != LoginMode.RESET_LEGACY_ADMIN && enteredUsername.isBlank()) {
            showMessage("login.error.username", true);
            clearSecrets(enteredPassword, confirmedPassword);
            return;
        }
        if (enteredPassword.length == 0) {
            showMessage("login.error.password", true);
            clearSecrets(enteredPassword, confirmedPassword);
            return;
        }
        if (mode != LoginMode.SIGN_IN && !Arrays.equals(enteredPassword, confirmedPassword)) {
            showMessage("login.error.passwordMismatch", true);
            clearSecrets(enteredPassword, confirmedPassword);
            return;
        }

        submit.setDisable(true);
        showMessage("login.working", false);
        LoginMode submittedMode = mode;
        Task<UserAccounts.User> task = new Task<>() {
            @Override
            protected UserAccounts.User call() throws Exception {
                try {
                    UserAccounts accounts = new UserAccounts();
                    if (submittedMode == LoginMode.FIRST_ADMIN) {
                        accounts.createFirstAdmin(enteredUsername, enteredPassword);
                        accounts.upgradeLegacyPasswords();
                        return null;
                    }
                    if (submittedMode == LoginMode.RESET_LEGACY_ADMIN) {
                        accounts.replaceLegacyAdminPassword(enteredPassword);
                        accounts.upgradeLegacyPasswords();
                        return null;
                    }
                    return accounts.authenticate(enteredUsername, enteredPassword);
                } finally {
                    clearSecrets(enteredPassword, confirmedPassword);
                }
            }
        };
        task.setOnSucceeded(event -> {
            try {
                submit.setDisable(false);
                if (submittedMode != LoginMode.SIGN_IN) {
                    mode = LoginMode.SIGN_IN;
                    username.setDisable(false);
                    if (submittedMode == LoginMode.RESET_LEGACY_ADMIN) {
                        username.setText(LEGACY_ADMIN);
                    }
                    password.clear();
                    confirmation.clear();
                    configure(mode);
                    showMessage("login.setupComplete", false);
                    return;
                }

                UserAccounts.User user = task.getValue();
                if (user == null) {
                    showMessage("login.error.invalidCredentials", true);
                    password.clear();
                    password.requestFocus();
                    return;
                }

                Session.start(user.id(), user.username(), user.role());
                FxRouter.showDashboard();
            } catch (RuntimeException exception) {
                submit.setDisable(false);
                LOGGER.log(Level.SEVERE, "Authentication succeeded, but the next screen could not be opened.", exception);
                Session.clear();
                password.clear();
                confirmation.clear();
                showMessage("login.error.unexpected", true);
            }
        });
        task.setOnFailed(event -> {
            submit.setDisable(false);
            Throwable error = task.getException();
            LOGGER.log(Level.SEVERE, "Sign-in or account setup failed.", error);
            password.clear();
            confirmation.clear();
            if (error instanceof IllegalArgumentException || error instanceof IllegalStateException) {
                message.setText(error.getMessage());
            } else if (error instanceof SQLException) {
                showMessage("login.error.database", true);
            } else {
                showMessage("login.error.unexpected", true);
            }
        });
        Thread worker = new Thread(task, "ushanthamart-authentication");
        worker.setDaemon(true);
        worker.start();
    }

    private void renderText() {
        if (title == null) {
            return;
        }
        title.setText(FxMessages.text(switch (mode) {
            case SIGN_IN -> "login.title";
            case FIRST_ADMIN -> "login.firstAdmin.title";
            case RESET_LEGACY_ADMIN -> "login.resetAdmin.title";
        }));
        subtitle.setText(FxMessages.text(switch (mode) {
            case SIGN_IN -> "login.subtitle";
            case FIRST_ADMIN -> "login.firstAdmin.subtitle";
            case RESET_LEGACY_ADMIN -> "login.resetAdmin.subtitle";
        }));
        storeName.setText(FxMessages.text("brand.store"));
        systemName.setText(FxMessages.text("brand.system"));
        tagline.setText(FxMessages.text("login.brandTagline"));
        authorized.setText(FxMessages.text("login.authorized"));
        usernameLabel.setText(FxMessages.text("login.username"));
        passwordLabel.setText(FxMessages.text("login.password"));
        confirmPasswordLabel.setText(FxMessages.text("login.confirmPassword"));
        username.setPromptText(FxMessages.text("login.username.prompt"));
        password.setPromptText(FxMessages.text("login.password.prompt"));
        confirmation.setPromptText(FxMessages.text("login.confirmPassword.prompt"));
        submit.setText(FxMessages.text(switch (mode) {
            case SIGN_IN -> "login.signIn";
            case FIRST_ADMIN -> "login.createAdmin";
            case RESET_LEGACY_ADMIN -> "login.resetAdmin";
        }));
    }

    private void showMessage(String key, boolean error) {
        message.setText(FxMessages.text(key));
        message.getStyleClass().removeAll("status-error", "status-success");
        message.getStyleClass().add(error ? "status-error" : "status-success");
    }

    private static void clearSecrets(char[]... secrets) {
        for (char[] secret : secrets) {
            Arrays.fill(secret, '\0');
        }
    }
}
