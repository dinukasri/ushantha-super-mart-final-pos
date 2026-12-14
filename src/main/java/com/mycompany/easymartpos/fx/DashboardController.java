package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.model.ReportType;
import com.mycompany.easymartpos.service.Authorization;
import com.mycompany.easymartpos.service.ReportsService;
import com.mycompany.easymartpos.service.Session;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

public final class DashboardController {
    private static final Logger LOGGER = Logger.getLogger(DashboardController.class.getName());

    @FXML private VBox navigation;
    @FXML private GridPane quickActions;
    @FXML private GridPane metrics;
    @FXML private Label userName;
    @FXML private Label userRole;
    @FXML private Label welcome;
    @FXML private Label todaySales;
    @FXML private Label transactions;
    @FXML private Label lowStock;
    @FXML private Label expenses;
    @FXML private Label currentDate;
    @FXML private Label quickActionsTitle;
    @FXML private Label storeName;
    @FXML private Label systemName;
    @FXML private Label todaySalesTitle;
    @FXML private Label transactionsTitle;
    @FXML private Label lowStockTitle;
    @FXML private Label expensesTitle;

    @FXML
    private void initialize() {
        render();
        loadDashboardSummary();
    }

    @FXML
    private void logout() {
        FxRouter.logout();
    }

    private void render() {
        if (navigation == null) {
            return;
        }
        userName.setText(Session.currentCashierName());
        userRole.setText(FxMessages.text("role." + Session.currentRole().toLowerCase()));
        currentDate.setText(LocalDate.now().toString());
        welcome.setText(FxMessages.text(Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)
                ? "dashboard.welcome.admin" : "dashboard.welcome.cashier"));
        quickActionsTitle.setText(FxMessages.text("dashboard.quickActions"));
        storeName.setText(FxMessages.text("brand.store"));
        systemName.setText(FxMessages.text("brand.system"));
        todaySalesTitle.setText(FxMessages.text("dashboard.todaySales"));
        transactionsTitle.setText(FxMessages.text("dashboard.transactions"));
        lowStockTitle.setText(FxMessages.text("dashboard.lowStock"));
        expensesTitle.setText(FxMessages.text("dashboard.expenses"));
        buildNavigation();
        buildQuickActions();
        boolean admin = Authorization.isAllowed(Authorization.Permission.ADMINISTRATION);
        metrics.setVisible(admin);
        metrics.setManaged(admin);
        if (!admin) {
            todaySales.setText(FxMessages.text("dashboard.cashierMetrics"));
        }
    }

    private void buildNavigation() {
        navigation.getChildren().clear();
        addSection("nav.dashboard", new Entry("dashboard", "nav.dashboard", null));
        addSection("nav.sales", new Entry("checkout", "nav.newSale", "checkout"),
                new Entry("sales-history", "nav.salesHistory", "sales-history"));
        if (Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)) {
            addSection("nav.inventory", new Entry("products", "nav.products", "products"),
                    new Entry("suppliers", "nav.suppliers", "suppliers"),
                    new Entry("purchases", "nav.purchases", "purchases"),
                    new Entry("stock-movements", "nav.stockMovements", "stock-movements"));
            addSection("nav.business", new Entry("customers", "nav.customers", "customers"),
                    new Entry("promotions", "nav.promotions", "promotions"),
                    new Entry("expenses", "nav.expenses", "expenses"),
                    new Entry("reports", "nav.reports", "reports"),
                    new Entry("daily-sales", "nav.dailySales", "daily-sales"),
                    new Entry("daily-profit", "nav.dailyProfit", "daily-profit"));
            addSection("nav.management", new Entry("cashier-shifts", "nav.cashierShifts", "cashier-shifts"),
                    new Entry("backup-restore", "nav.backupRestore", "backup-restore"),
                    new Entry("user-accounts", "nav.userAccounts", "user-accounts"));
        } else {
            addSection("nav.shift", new Entry("start-shift", "nav.startShift", "start-shift"),
                    new Entry("close-shift", "nav.closeShift", "close-shift"));
        }
        addSection("nav.account", new Entry("change-password", "nav.changePassword", "change-password"));
    }

    private void addSection(String sectionKey, Entry... entries) {
        Label section = new Label(FxMessages.text(sectionKey));
        section.getStyleClass().add("nav-section");
        navigation.getChildren().add(section);
        for (Entry entry : entries) {
            Button button = new Button(FxMessages.text(entry.labelKey()));
            button.setMaxWidth(Double.MAX_VALUE);
            button.getStyleClass().add("nav-button");
            button.setOnAction(event -> {
                if (entry.screen() == null) {
                    loadDashboardSummary();
                } else {
                    FxRouter.openLegacyScreen(entry.screen());
                }
            });
            navigation.getChildren().add(button);
        }
    }

    private void buildQuickActions() {
        quickActions.getChildren().clear();
        List<Entry> actions = new ArrayList<>();
        actions.add(new Entry("checkout", "nav.newSale", "checkout"));
        actions.add(new Entry("sales-history", "nav.salesHistory", "sales-history"));
        if (Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)) {
            actions.add(new Entry("products", "nav.products", "products"));
            actions.add(new Entry("reports", "nav.reports", "reports"));
            actions.add(new Entry("backup-restore", "nav.backupRestore", "backup-restore"));
        } else {
            actions.add(new Entry("start-shift", "nav.startShift", "start-shift"));
            actions.add(new Entry("close-shift", "nav.closeShift", "close-shift"));
        }
        int columns = Authorization.isAllowed(Authorization.Permission.ADMINISTRATION) ? 3 : 2;
        for (int index = 0; index < actions.size(); index++) {
            Entry action = actions.get(index);
            Button card = new Button(FxMessages.text(action.labelKey()));
            card.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
            card.getStyleClass().add("action-card");
            card.setOnAction(event -> FxRouter.openLegacyScreen(action.screen()));
            quickActions.add(card, index % columns, index / columns);
        }
    }

    private void loadDashboardSummary() {
        if (!Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)) {
            return;
        }
        Task<ReportsService.DashboardSummary> task = new Task<>() {
            @Override
            protected ReportsService.DashboardSummary call() throws Exception {
                return new ReportsService().storeWideDashboardSummary(LocalDate.now());
            }
        };
        task.setOnSucceeded(event -> {
            ReportsService.DashboardSummary summary = task.getValue();
            todaySales.setText(money(summary.todaySales()));
            transactions.setText(Long.toString(summary.todayTransactions()));
            lowStock.setText(Long.toString(summary.lowStockCount()));
            expenses.setText(money(summary.todayExpenses()));
        });
        task.setOnFailed(event -> {
            LOGGER.log(Level.WARNING, "Dashboard summary could not be loaded.", task.getException());
            todaySales.setText(FxMessages.text("dashboard.unavailable"));
            transactions.setText("—");
            lowStock.setText("—");
            expenses.setText("—");
        });
        Thread worker = new Thread(task, "ushanthamart-dashboard-summary");
        worker.setDaemon(true);
        worker.start();
    }

    public void refreshAfterSale() {
        loadDashboardSummary();
    }

    private static String money(BigDecimal amount) {
        return "LKR " + amount.setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private record Entry(String id, String labelKey, String screen) { }
}
