package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.ui.BackupRestoreFrame;
import com.mycompany.easymartpos.ui.CashierShiftDialog;
import com.mycompany.easymartpos.ui.CashierShiftHistoryFrame;
import com.mycompany.easymartpos.ui.PromotionForm;
import com.mycompany.easymartpos.ui.ReportsFrame;
import com.mycompany.easymartpos.ui.StockAdjustmentFrame;
import com.mycompany.easymartpos.service.ShiftService;
import com.mycompany.easymartpos.service.Session;
import com.mycompany.easymartpos.service.Authorization;
import com.mycompany.easymartpos.CustomerForm;
import com.mycompany.easymartpos.ExpenseForm;
import com.mycompany.easymartpos.PurchaseForm;
import com.mycompany.easymartpos.SupplierForm;
import java.io.IOException;
import java.awt.Window;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.GridPane;
import javafx.geometry.Insets;
import javafx.scene.image.Image;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javax.swing.SwingUtilities;

public final class FxRouter {
    private static final Logger LOGGER = Logger.getLogger(FxRouter.class.getName());
    private static final SessionWindowRegistry SESSION_WINDOWS = new SessionWindowRegistry();
    private static final String RESOURCE_ROOT = "/";
    private static Stage stage;
    private static DashboardController dashboardController;

    private FxRouter() { }

    public static void initialize(Stage primaryStage) {
        stage = primaryStage;
        stage.setTitle("Ushantha Super Mart Management System");
        try (var iconStream = FxRouter.class.getResourceAsStream("/images/app-logo.png")) {
            if (iconStream != null) {
                stage.getIcons().add(new Image(iconStream));
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.log(Level.WARNING, "The application icon could not be loaded.", exception);
        }
    }

    public static void showProducts() {
        try {
            Parent root = loader("fxml/products.fxml").load();
            stage.setScene(scene(root));
            stage.setTitle("Ushantha Super Mart | Products");
            stage.setWidth(1280);
            stage.setHeight(800);
            stage.setMinWidth(1000);
            stage.setMinHeight(650);
            stage.centerOnScreen();
        } catch (IOException | RuntimeException exception) {
            showNavigationError("Product Management", exception);
        }
    }

    public static void showSalesHistory() {
        try {
            Parent root = loader("fxml/sales-history.fxml").load();
            stage.setScene(scene(root));
            stage.setTitle("Ushantha Super Mart | Sales History");
            stage.setWidth(1180);
            stage.setHeight(700);
            stage.setMinWidth(940);
            stage.setMinHeight(560);
            stage.centerOnScreen();
        } catch (IOException | RuntimeException exception) {
            showNavigationError("Sales History", exception);
        }
    }

    public static void showSplash(String message) {
        Label label = new Label(message);
        label.getStyleClass().add("splash-message");
        ProgressIndicator progress = new ProgressIndicator();
        progress.setMaxSize(42, 42);
        VBox root = new VBox(16, label, progress);
        root.getStyleClass().add("splash");
        stage.setScene(scene(root));
        stage.setWidth(440);
        stage.setHeight(190);
        stage.setResizable(false);
        stage.centerOnScreen();
        stage.show();
    }

    public static void updateSplash(String message) {
        if (stage.getScene() != null && stage.getScene().getRoot() instanceof VBox root
                && !root.getChildren().isEmpty() && root.getChildren().get(0) instanceof Label label) {
            label.setText(message);
        }
    }

    public static void showLogin(LoginMode mode) {
        try {
            FXMLLoader loader = loader("fxml/login.fxml");
            Parent root = loader.load();
            LoginController controller = loader.getController();
            controller.configure(mode);
            dashboardController = null;
            stage.setScene(scene(root));
            stage.setWidth(980);
            stage.setHeight(620);
            stage.setMinWidth(820);
            stage.setMinHeight(540);
            stage.setResizable(true);
            stage.centerOnScreen();
            stage.show();
        } catch (IOException | RuntimeException exception) {
            showNavigationError("Sign In", exception);
        }
    }

    public static void showDashboard() {
        if (!Session.isAuthenticated()) {
            showLogin(LoginMode.SIGN_IN);
            return;
        }
        try {
            FXMLLoader dashboardLoader = loader("fxml/dashboard.fxml");
            Parent root = dashboardLoader.load();
            dashboardController = dashboardLoader.getController();
            stage.setScene(scene(root));
            stage.setWidth(1366);
            stage.setHeight(768);
            stage.setMinWidth(1120);
            stage.setMinHeight(650);
            stage.setResizable(true);
            stage.centerOnScreen();
            stage.show();
        } catch (IOException | RuntimeException exception) {
            showNavigationError("Dashboard", exception);
        }
    }

    public static void showUserAccounts() {
        if (!Session.isAuthenticated()) {
            showLogin(LoginMode.SIGN_IN);
            return;
        }
        try {
            Authorization.requireAdmin();
            Parent root = loader("fxml/user-accounts.fxml").load();
            stage.setScene(scene(root));
            stage.setTitle("Ushantha Super Mart | User Accounts");
            stage.setWidth(920);
            stage.setHeight(640);
            stage.setMinWidth(760);
            stage.setMinHeight(520);
            stage.centerOnScreen();
        } catch (IOException | RuntimeException exception) {
            showNavigationError("User Accounts", exception);
        }
    }

    public static void showChangePasswordDialog() {
        if (!Session.isAuthenticated()) {
            showLogin(LoginMode.SIGN_IN);
            return;
        }
        PasswordField current = new PasswordField();
        PasswordField replacement = new PasswordField();
        PasswordField confirmation = new PasswordField();
        current.setPromptText(FxMessages.text("account.currentPassword"));
        replacement.setPromptText(FxMessages.text("account.newPassword"));
        confirmation.setPromptText(FxMessages.text("account.confirmPassword"));
        GridPane fields = new GridPane();
        fields.setHgap(10);
        fields.setVgap(10);
        fields.setPadding(new Insets(12));
        fields.addRow(0, new Label(FxMessages.text("account.currentPassword")), current);
        fields.addRow(1, new Label(FxMessages.text("account.newPassword")), replacement);
        fields.addRow(2, new Label(FxMessages.text("account.confirmPassword")), confirmation);
        javafx.scene.control.Dialog<ButtonType> dialog = new javafx.scene.control.Dialog<>();
        dialog.setTitle(FxMessages.text("account.changePassword"));
        dialog.setHeaderText(FxMessages.text("account.changePassword"));
        dialog.getDialogPane().setContent(fields);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.OK, ButtonType.CANCEL);
        if (stage != null && stage.isShowing()) dialog.initOwner(stage);
        if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;

        char[] oldPassword = current.getText().toCharArray();
        char[] newPassword = replacement.getText().toCharArray();
        char[] repeated = confirmation.getText().toCharArray();
        current.clear();
        replacement.clear();
        confirmation.clear();
        if (!java.util.Arrays.equals(newPassword, repeated)) {
            clearSecrets(oldPassword, newPassword, repeated);
            showMessage(Alert.AlertType.ERROR, FxMessages.text("account.changePassword"),
                    FxMessages.text("account.passwordMismatch"));
            return;
        }
        javafx.concurrent.Task<Void> task = new javafx.concurrent.Task<>() {
            @Override
            protected Void call() throws Exception {
                try {
                    new com.mycompany.easymartpos.service.UserAccounts().changeOwnPassword(oldPassword, newPassword);
                    return null;
                } finally {
                    clearSecrets(oldPassword, newPassword, repeated);
                }
            }
        };
        task.setOnSucceeded(event -> showMessage(Alert.AlertType.INFORMATION,
                FxMessages.text("account.changePassword"), FxMessages.text("account.passwordChanged")));
        task.setOnFailed(event -> showMessage(Alert.AlertType.ERROR,
                FxMessages.text("account.changePassword"), task.getException().getMessage()));
        Thread worker = new Thread(task, "ushanthamart-password-change");
        worker.setDaemon(true);
        worker.start();
    }

    public static void openCheckout() {
        if (!Session.isAuthenticated()) {
            showLogin(LoginMode.SIGN_IN);
            return;
        }
        try {
            FXMLLoader checkoutLoader = loader("fxml/checkout.fxml");
            Parent root = checkoutLoader.load();
            CheckoutController controller = checkoutLoader.getController();
            controller.setSaleCompletedListener(() -> {
                if (dashboardController != null) dashboardController.refreshAfterSale();
            });
            Stage checkout = new Stage();
            checkout.initOwner(stage);
            checkout.setTitle("Ushantha Super Mart | Checkout");
            checkout.setScene(scene(root));
            checkout.setWidth(1440);
            checkout.setHeight(900);
            checkout.setMinWidth(1180);
            checkout.setMinHeight(720);
            checkout.setMaximized(true);
            AutoCloseable windowRegistration = SESSION_WINDOWS.register(checkout::close);
            checkout.setOnHidden(event -> {
                try {
                    windowRegistration.close();
                } catch (Exception exception) {
                    LOGGER.log(Level.WARNING, "Checkout window registration could not be cleared.", exception);
                }
                if (dashboardController != null) dashboardController.refreshAfterSale();
            });
            checkout.show();
        } catch (IOException | RuntimeException exception) {
            showNavigationError("Checkout", exception);
        }
    }

    public static void showStartupError(Throwable error) {
        LOGGER.log(Level.SEVERE, "Application startup failed.", error);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("Ushantha Super Mart Management System");
        alert.setHeaderText("The application could not start.");
        alert.setContentText(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
        alert.showAndWait();
        Platform.exit();
    }

    public static void openLegacyScreen(String screen) {
        if (!Session.isAuthenticated()) {
            showLogin(LoginMode.SIGN_IN);
            return;
        }
        if ("checkout".equals(screen)) {
            openCheckout();
            return;
        }
        if ("user-accounts".equals(screen)) {
            showUserAccounts();
            return;
        }
        if ("change-password".equals(screen)) {
            showChangePasswordDialog();
            return;
        }
        if ("dashboard".equals(screen)) {
            showDashboard();
            return;
        }
        SwingUtilities.invokeLater(() -> {
            try {
                if (!Session.isAuthenticated()) return;
                switch (screen) {
                    case "sales-history" -> Platform.runLater(() -> showProtectedScreen(FxRouter::showSalesHistory));
                    case "products" -> Platform.runLater(() -> showProtectedScreen(FxRouter::showProducts));
                    case "stock-adjustment" -> new StockAdjustmentFrame().setVisible(true);
                    case "customers" -> new CustomerForm().setVisible(true);
                    case "promotions" -> new PromotionForm().setVisible(true);
                    case "suppliers" -> new SupplierForm().setVisible(true);
                    case "purchases" -> new PurchaseForm().setVisible(true);
                    case "expenses" -> new ExpenseForm().setVisible(true);
                    case "reports" -> new ReportsFrame().setVisible(true);
                    case "daily-sales" -> new ReportsFrame(com.mycompany.easymartpos.model.ReportType.DAILY_SALES).setVisible(true);
                    case "daily-profit" -> new ReportsFrame(com.mycompany.easymartpos.model.ReportType.DAILY_PROFIT).setVisible(true);
                    case "cashier-shifts" -> new CashierShiftHistoryFrame().setVisible(true);
                    case "stock-movements" -> new ReportsFrame(com.mycompany.easymartpos.model.ReportType.STOCK_MOVEMENTS).setVisible(true);
                    case "backup-restore" -> new BackupRestoreFrame().setVisible(true);
                    case "start-shift" -> CashierShiftDialog.start(null, new ShiftService());
                    case "close-shift" -> CashierShiftDialog.close(null, new ShiftService());
                    default -> throw new IllegalArgumentException("Unknown application screen: " + screen);
                }
            } catch (RuntimeException exception) {
                LOGGER.log(Level.SEVERE, "Unable to open screen " + screen, exception);
                Platform.runLater(() -> showNavigationError(screen, exception));
            }
        });
    }

    public static void logout() {
        Session.clear();
        SESSION_WINDOWS.closeAll();
        SwingUtilities.invokeLater(() -> {
            for (Window window : Window.getWindows()) {
                if (!window.isDisplayable()) continue;
                try {
                    window.dispose();
                } catch (RuntimeException exception) {
                    LOGGER.log(Level.WARNING, "A Swing window could not be closed during logout.", exception);
                }
            }
        });
        showLogin(LoginMode.SIGN_IN);
    }

    public static void openLegacyStockAdjustment(int productId) {
        if (!Session.isAuthenticated()) {
            showLogin(LoginMode.SIGN_IN);
            return;
        }
        SwingUtilities.invokeLater(() -> {
            if (!Session.isAuthenticated()) return;
            try {
                new StockAdjustmentFrame(productId).setVisible(true);
            } catch (RuntimeException exception) {
                LOGGER.log(Level.SEVERE, "Unable to open stock adjustment.", exception);
                Platform.runLater(() -> showNavigationError("Stock Adjustment", exception));
            }
        });
    }

    private static void showNavigationError(String screen, Throwable error) {
        LOGGER.log(Level.SEVERE, "Unable to open " + screen + ".", error);
        Runnable showAlert = () -> {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Ushantha Super Mart Management System");
            alert.setHeaderText("Unable to open " + screen + ".");
            alert.setContentText(error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage());
            if (stage != null && stage.isShowing()) alert.initOwner(stage);
            alert.showAndWait();
        };
        if (Platform.isFxApplicationThread()) showAlert.run();
        else Platform.runLater(showAlert);
    }

    private static void showProtectedScreen(Runnable openScreen) {
        if (Session.isAuthenticated()) openScreen.run();
        else showLogin(LoginMode.SIGN_IN);
    }

    private static void clearSecrets(char[]... secrets) {
        for (char[] secret : secrets) java.util.Arrays.fill(secret, '\0');
    }

    private static void showMessage(Alert.AlertType type, String title, String detail) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(title);
        alert.setContentText(detail == null || detail.isBlank()
                ? FxMessages.text("account.operationFailed") : detail);
        if (stage != null && stage.isShowing()) alert.initOwner(stage);
        alert.showAndWait();
    }

    private static FXMLLoader loader(String resource) {
        FXMLLoader loader = new FXMLLoader(FxRouter.class.getResource(RESOURCE_ROOT + resource),
                FxMessages.resourceBundle());
        loader.setControllerFactory(type -> {
            if (type == LoginController.class) {
                return new LoginController();
            }
            if (type == DashboardController.class) {
                return new DashboardController();
            }
            if (type == UserAccountsController.class) {
                return new UserAccountsController();
            }
            if (type == SalesHistoryController.class) {
                return new SalesHistoryController();
            }
            if (type == ProductManagementController.class) {
                return new ProductManagementController();
            }
            if (type == CheckoutController.class) {
                return new CheckoutController();
            }
            try {
                return type.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Unable to create screen controller " + type.getName(), exception);
            }
        });
        return loader;
    }

    private static Scene scene(Parent root) {
        Scene scene = new Scene(root);
        var stylesheet = FxRouter.class.getResource("/css/app.css");
        if (stylesheet == null) {
            throw new IllegalStateException("The JavaFX stylesheet /css/app.css is missing.");
        }
        scene.getStylesheets().add(stylesheet.toExternalForm());
        return scene;
    }
}
