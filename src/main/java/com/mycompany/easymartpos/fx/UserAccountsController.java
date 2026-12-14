package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.service.Authorization;
import com.mycompany.easymartpos.service.Session;
import com.mycompany.easymartpos.service.UserAccounts;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.beans.property.ReadOnlyObjectWrapper;

public final class UserAccountsController {
    private static final Logger LOGGER = Logger.getLogger(UserAccountsController.class.getName());
    private final UserAccounts accounts = new UserAccounts();

    @FXML private TableView<UserAccounts.User> usersTable;
    @FXML private TableColumn<UserAccounts.User, String> usernameColumn;
    @FXML private TableColumn<UserAccounts.User, String> roleColumn;
    @FXML private TableColumn<UserAccounts.User, String> activeColumn;
    @FXML private Button resetPasswordButton;
    @FXML private Button toggleUserButton;
    @FXML private Label status;

    @FXML
    private void initialize() {
        Authorization.requireAdmin();
        usernameColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().username()));
        roleColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().role()));
        activeColumn.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(
                FxMessages.text(cell.getValue().active() ? "account.active" : "account.inactive")));
        usersTable.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, selected) -> {
            resetPasswordButton.setDisable(selected == null);
            toggleUserButton.setDisable(selected == null || selected.id() == Session.currentUserId());
            if (selected != null) {
                toggleUserButton.setText(FxMessages.text(selected.active() ? "account.disable" : "account.enable"));
            }
        });
        render();
        loadUsers();
    }

    @FXML
    private void returnToDashboard() {
        FxRouter.showDashboard();
    }

    @FXML
    private void addUser() {
        Authorization.requireAdmin();
        TextField username = new TextField();
        ComboBox<String> role = new ComboBox<>();
        role.getItems().setAll("CASHIER", "ADMIN");
        role.getSelectionModel().selectFirst();
        PasswordField password = new PasswordField();
        PasswordField confirmation = new PasswordField();
        GridPane fields = fields(
                FxMessages.text("account.username"), username,
                FxMessages.text("account.role"), role,
                FxMessages.text("account.newPassword"), password,
                FxMessages.text("account.confirmPassword"), confirmation);
        Dialog<ButtonType> dialog = dialog(FxMessages.text("account.addUser"), fields);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        char[] entered = password.getText().toCharArray();
        char[] repeated = confirmation.getText().toCharArray();
        password.clear();
        confirmation.clear();
        if (!Arrays.equals(entered, repeated)) {
            clearSecrets(entered, repeated);
            showError(FxMessages.text("account.passwordMismatch"));
            return;
        }
        String enteredUsername = username.getText();
        String selectedRole = role.getValue();
        runAccountTask(FxMessages.text("account.creatingUser"), () -> {
            try {
                accounts.createUser(enteredUsername, entered, selectedRole);
            } finally {
                clearSecrets(entered, repeated);
            }
        }, FxMessages.text("account.userCreated"));
    }

    @FXML
    private void resetPassword() {
        Authorization.requireAdmin();
        UserAccounts.User selected = selectedUser();
        if (selected == null) return;
        PasswordField password = new PasswordField();
        PasswordField confirmation = new PasswordField();
        Dialog<ButtonType> dialog = dialog(FxMessages.text("account.resetPassword"),
                fields(FxMessages.text("account.newPassword"), password,
                        FxMessages.text("account.confirmPassword"), confirmation));
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        char[] entered = password.getText().toCharArray();
        char[] repeated = confirmation.getText().toCharArray();
        password.clear();
        confirmation.clear();
        if (!Arrays.equals(entered, repeated)) {
            clearSecrets(entered, repeated);
            showError(FxMessages.text("account.passwordMismatch"));
            return;
        }
        runAccountTask(FxMessages.text("account.resettingPassword"), () -> {
            try {
                accounts.resetPassword(selected.id(), entered);
            } finally {
                clearSecrets(entered, repeated);
            }
        }, FxMessages.text("account.passwordReset"));
    }

    @FXML
    private void toggleUser() {
        Authorization.requireAdmin();
        UserAccounts.User selected = selectedUser();
        if (selected == null) return;
        if (selected.id() == Session.currentUserId()) {
            showError(FxMessages.text("account.cannotDisableSelf"));
            return;
        }
        boolean active = !selected.active();
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION);
        confirmation.setTitle(FxMessages.text("account.userAccounts"));
        confirmation.setHeaderText(FxMessages.text(active ? "account.confirmEnable" : "account.confirmDisable"));
        confirmation.setContentText(selected.username());
        confirmation.getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
        runAccountTask(FxMessages.text("account.updatingUser"), () -> accounts.setActive(selected.id(), active),
                FxMessages.text(active ? "account.userEnabled" : "account.userDisabled"));
    }

    private void loadUsers() {
        Task<List<UserAccounts.User>> task = new Task<>() {
            @Override
            protected List<UserAccounts.User> call() throws Exception {
                return accounts.listUsers();
            }
        };
        task.setOnSucceeded(event -> {
            usersTable.getItems().setAll(task.getValue());
            status.setText(FxMessages.text("account.userCount") + ": " + task.getValue().size());
        });
        task.setOnFailed(event -> {
            LOGGER.log(Level.SEVERE, "User accounts could not be loaded.", task.getException());
            showError(message(task.getException()));
        });
        Thread worker = new Thread(task, "ushanthamart-user-list");
        worker.setDaemon(true);
        worker.start();
    }

    private void runAccountTask(String working, CheckedAction action, String success) {
        status.setText(working);
        setActionsDisabled(true);
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                action.run();
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            status.setText(success);
            setActionsDisabled(false);
            loadUsers();
        });
        task.setOnFailed(event -> {
            setActionsDisabled(false);
            LOGGER.log(Level.SEVERE, "User account operation failed.", task.getException());
            showError(message(task.getException()));
        });
        Thread worker = new Thread(task, "ushanthamart-user-account-operation");
        worker.setDaemon(true);
        worker.start();
    }

    private void setActionsDisabled(boolean disabled) {
        usersTable.setDisable(disabled);
        resetPasswordButton.setDisable(disabled || selectedUser() == null);
        UserAccounts.User selected = selectedUser();
        toggleUserButton.setDisable(disabled || selected == null || selected.id() == Session.currentUserId());
    }

    private UserAccounts.User selectedUser() {
        return usersTable.getSelectionModel().getSelectedItem();
    }

    private void render() {
        if (usersTable == null) return;
        usernameColumn.setText(FxMessages.text("account.username"));
        roleColumn.setText(FxMessages.text("account.role"));
        activeColumn.setText(FxMessages.text("account.status"));
        resetPasswordButton.setText(FxMessages.text("account.resetPassword"));
        toggleUserButton.setText(FxMessages.text("account.disable"));
    }

    private static GridPane fields(Object... values) {
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(12));
        for (int index = 0; index < values.length; index += 2) {
            grid.addRow(index / 2, new Label((String) values[index]), (javafx.scene.Node) values[index + 1]);
        }
        return grid;
    }

    private static Dialog<ButtonType> dialog(String title, GridPane content) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(title);
        dialog.getDialogPane().setContent(content);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        return dialog;
    }

    private static void showError(String detail) {
        Alert alert = new Alert(Alert.AlertType.ERROR, detail, ButtonType.OK);
        alert.setTitle(FxMessages.text("account.userAccounts"));
        alert.setHeaderText(FxMessages.text("account.operationFailed"));
        alert.showAndWait();
    }

    private static String message(Throwable error) {
        return error == null || error.getMessage() == null || error.getMessage().isBlank()
                ? FxMessages.text("account.operationFailed") : error.getMessage();
    }

    private static void clearSecrets(char[]... secrets) {
        for (char[] secret : secrets) Arrays.fill(secret, '\0');
    }

    @FunctionalInterface
    private interface CheckedAction {
        void run() throws Exception;
    }
}
