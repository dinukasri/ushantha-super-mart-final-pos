package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.model.ReceiptData;
import com.mycompany.easymartpos.model.SaleHistoryRow;
import com.mycompany.easymartpos.service.Authorization;
import com.mycompany.easymartpos.service.ReceiptService;
import com.mycompany.easymartpos.service.SalesService;
import com.mycompany.easymartpos.service.Session;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.print.PrinterJob;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

public final class SalesHistoryController {
    private static final Logger LOGGER = Logger.getLogger(SalesHistoryController.class.getName());
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final int PAGE_SIZE = 100;
    private final SalesService sales = new SalesService();
    private final ReceiptService receipts = new ReceiptService();

    @FXML private TextField search;
    @FXML private TableView<SaleHistoryRow> table;
    @FXML private TableColumn<SaleHistoryRow, Number> idColumn;
    @FXML private TableColumn<SaleHistoryRow, String> invoiceColumn;
    @FXML private TableColumn<SaleHistoryRow, String> customerColumn;
    @FXML private TableColumn<SaleHistoryRow, String> dateColumn;
    @FXML private TableColumn<SaleHistoryRow, String> totalColumn;
    @FXML private TableColumn<SaleHistoryRow, String> paymentColumn;
    @FXML private TableColumn<SaleHistoryRow, String> statusColumn;
    @FXML private Button voidButton;
    @FXML private Label status;
    @FXML private Label title;
    @FXML private Button dashboardButton;
    @FXML private Button searchButton;
    @FXML private Button receiptButton;
    @FXML private Button previousPageButton;
    @FXML private Button nextPageButton;
    private int pageOffset;
    private boolean hasNextPage;

    @FXML
    private void initialize() {
        Authorization.requireSalesHistory();
        idColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleIntegerProperty(value.getValue().saleId()));
        invoiceColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleStringProperty(value.getValue().invoiceNumber()));
        customerColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleStringProperty(value.getValue().customerName()));
        dateColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleStringProperty(
                value.getValue().saleDate() == null ? "" : value.getValue().saleDate().format(DATE_TIME)));
        totalColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleStringProperty(money(value.getValue().total())));
        paymentColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleStringProperty(value.getValue().paymentMethod()));
        statusColumn.setCellValueFactory(value -> new javafx.beans.property.SimpleStringProperty(value.getValue().status()));
        voidButton.setVisible(Authorization.isAllowed(Authorization.Permission.ADMINISTRATION));
        voidButton.setManaged(voidButton.isVisible());
        render();
        loadSales(0);
    }

    @FXML
    private void search() {
        loadSales(0);
    }

    @FXML
    private void previousPage() {
        if (pageOffset > 0) loadSales(Math.max(0, pageOffset - PAGE_SIZE));
    }

    @FXML
    private void nextPage() {
        if (hasNextPage) loadSales(pageOffset + PAGE_SIZE);
    }

    @FXML
    private void returnToDashboard() {
        FxRouter.showDashboard();
    }

    @FXML
    private void previewReceipt() {
        SaleHistoryRow selected = selectedSale();
        if (selected == null) {
            return;
        }
        Task<ReceiptData> task = new Task<>() {
            @Override
            protected ReceiptData call() throws Exception {
                return receipts.receiptFor(selected.saleId());
            }
        };
        task.setOnSucceeded(event -> showReceipt(task.getValue()));
        task.setOnFailed(event -> showError("Sales History", task.getException()));
        start(task, "ushanthamart-receipt-load");
    }

    @FXML
    private void voidSelectedSale() {
        Authorization.requireAdmin();
        SaleHistoryRow sale = selectedSale();
        if (sale == null) {
            return;
        }
        if (!"COMPLETED".equals(sale.status())) {
            showMessage(Alert.AlertType.WARNING, "Sales History", FxMessages.text("salesHistory.error.notCompleted"));
            return;
        }
        Alert confirmation = new Alert(Alert.AlertType.CONFIRMATION,
                FxMessages.text("salesHistory.confirmVoid") + " " + sale.invoiceNumber(),
                ButtonType.OK, ButtonType.CANCEL);
        confirmation.setTitle(FxMessages.text("salesHistory.title"));
        confirmation.setHeaderText(FxMessages.text("salesHistory.void"));
        if (confirmation.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
            return;
        }
        TextInputDialog reasonDialog = new TextInputDialog();
        reasonDialog.setTitle(FxMessages.text("salesHistory.title"));
        reasonDialog.setHeaderText(FxMessages.text("salesHistory.void"));
        reasonDialog.setContentText(FxMessages.text("salesHistory.reason"));
        reasonDialog.getEditor().setPromptText(FxMessages.text("salesHistory.reason.prompt"));
        reasonDialog.showAndWait().ifPresent(reason -> voidSale(sale, reason));
    }

    private void voidSale(SaleHistoryRow sale, String reason) {
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                sales.voidSale(sale.saleId(), reason, Session.currentUserId());
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            setStatus(FxMessages.text("salesHistory.voidSuccess"), false);
            loadSales(pageOffset);
        });
        task.setOnFailed(event -> showError(FxMessages.text("salesHistory.title"), task.getException()));
        start(task, "ushanthamart-sale-void");
    }

    private void loadSales(int requestedOffset) {
        searchButton.setDisable(true);
        search.setDisable(true);
        previousPageButton.setDisable(true);
        nextPageButton.setDisable(true);
        setStatus(FxMessages.text("salesHistory.loading"), false);
        String query = search.getText();
        Task<SalesService.SalesPage> task = new Task<>() {
            @Override
            protected SalesService.SalesPage call() throws Exception {
                return sales.searchSalesPage(query, requestedOffset, PAGE_SIZE);
            }
        };
        task.setOnSucceeded(event -> {
            SalesService.SalesPage page = task.getValue();
            table.getItems().setAll(page.rows());
            pageOffset = requestedOffset;
            hasNextPage = page.hasMore();
            searchButton.setDisable(false);
            search.setDisable(false);
            previousPageButton.setDisable(pageOffset == 0);
            nextPageButton.setDisable(!hasNextPage);
            int currentPage = pageOffset / PAGE_SIZE + 1;
            setStatus(FxMessages.text("salesHistory.records") + ": " + page.rows().size()
                    + " - " + FxMessages.text("salesHistory.page") + " " + currentPage, false);
        });
        task.setOnFailed(event -> {
            searchButton.setDisable(false);
            search.setDisable(false);
            previousPageButton.setDisable(pageOffset == 0);
            nextPageButton.setDisable(!hasNextPage);
            showError(FxMessages.text("salesHistory.title"), task.getException());
        });
        start(task, "ushanthamart-sales-history");
    }

    private void showReceipt(ReceiptData receipt) {
        TextArea receiptText = new TextArea(formatReceipt(receipt));
        receiptText.setEditable(false);
        receiptText.setWrapText(false);
        receiptText.getStyleClass().add("receipt-preview");
        Button print = new Button(FxMessages.text("salesHistory.print"));
        print.getStyleClass().add("primary-button");
        VBox content = new VBox(10, receiptText, print);
        content.setPadding(new Insets(16));
        content.setPrefSize(520, 620);
        Stage window = new Stage();
        window.initOwner(table.getScene().getWindow());
        window.initModality(Modality.WINDOW_MODAL);
        window.setTitle(FxMessages.text("salesHistory.receipt") + " — " + receipt.invoiceNumber());
        window.setScene(new javafx.scene.Scene(content));
        window.getScene().getStylesheets().addAll(table.getScene().getStylesheets());
        print.setOnAction(event -> printReceipt(window, receiptText));
        window.show();
    }

    private void printReceipt(Stage owner, Node content) {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            showMessage(Alert.AlertType.WARNING, FxMessages.text("salesHistory.print"),
                    FxMessages.text("salesHistory.printUnavailable"));
            return;
        }
        if (!job.showPrintDialog(owner)) {
            job.cancelJob();
            return;
        }
        if (job.printPage(content)) {
            job.endJob();
            showMessage(Alert.AlertType.INFORMATION, FxMessages.text("salesHistory.print"),
                    FxMessages.text("salesHistory.printSubmitted"));
        } else {
            job.cancelJob();
            showMessage(Alert.AlertType.ERROR, FxMessages.text("salesHistory.print"),
                    FxMessages.text("salesHistory.printFailed"));
        }
    }

    private static String formatReceipt(ReceiptData receipt) {
        StringBuilder text = new StringBuilder();
        text.append("USHANTHA SUPER MART\n");
        text.append("========================================\n");
        text.append("Invoice: ").append(receipt.invoiceNumber()).append('\n');
        text.append("Date: ").append(receipt.saleDateTime().format(DATE_TIME)).append('\n');
        text.append("Cashier: ").append(receipt.cashier()).append('\n');
        text.append("Customer: ").append(receipt.customerName()).append('\n');
        text.append("----------------------------------------\n");
        for (ReceiptData.ReceiptItem item : receipt.items()) {
            text.append(item.productName()).append('\n')
                    .append("  ").append(item.quantity().stripTrailingZeros().toPlainString())
                    .append(" x ").append(money(item.finalUnitPrice()))
                    .append("  ").append(money(item.itemTotal())).append('\n');
        }
        text.append("----------------------------------------\n");
        text.append("Subtotal: ").append(money(receipt.subtotal())).append('\n');
        text.append("Discount: ").append(money(receipt.discount())).append('\n');
        text.append("TOTAL: ").append(money(receipt.grandTotal())).append('\n');
        for (ReceiptData.ReceiptPayment payment : receipt.payments()) {
            text.append(payment.method()).append(": ").append(money(payment.amount())).append('\n');
            if (payment.tenderedAmount() != null) {
                text.append("Tendered: ").append(money(payment.tenderedAmount())).append('\n');
            }
            if (payment.changeAmount() != null && payment.changeAmount().signum() > 0) {
                text.append("Change: ").append(money(payment.changeAmount())).append('\n');
            }
        }
        if (receipt.hasLoyaltyDetails()) {
            text.append("Loyalty points: ").append(receipt.loyaltyPoints()).append('\n');
        }
        return text.append("\nThank you for shopping with us!\n").toString();
    }

    private SaleHistoryRow selectedSale() {
        SaleHistoryRow selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showMessage(Alert.AlertType.INFORMATION, FxMessages.text("salesHistory.title"),
                    FxMessages.text("salesHistory.selectSale"));
        }
        return selected;
    }

    private void render() {
        if (title == null) {
            return;
        }
        title.setText(FxMessages.text("salesHistory.title"));
        dashboardButton.setText(FxMessages.text("nav.dashboard"));
        search.setPromptText(FxMessages.text("salesHistory.search.prompt"));
        searchButton.setText(FxMessages.text("salesHistory.search"));
        receiptButton.setText(FxMessages.text("salesHistory.receipt"));
        voidButton.setText(FxMessages.text("salesHistory.void"));
        previousPageButton.setText(FxMessages.text("salesHistory.previous"));
        nextPageButton.setText(FxMessages.text("salesHistory.next"));
        idColumn.setText(FxMessages.text("salesHistory.column.id"));
        invoiceColumn.setText(FxMessages.text("salesHistory.column.invoice"));
        customerColumn.setText(FxMessages.text("salesHistory.column.customer"));
        dateColumn.setText(FxMessages.text("salesHistory.column.date"));
        totalColumn.setText(FxMessages.text("salesHistory.column.total"));
        paymentColumn.setText(FxMessages.text("salesHistory.column.payment"));
        statusColumn.setText(FxMessages.text("salesHistory.column.status"));
    }

    private void setStatus(String text, boolean error) {
        status.setText(text);
        status.getStyleClass().removeAll("status-error", "status-success");
        status.getStyleClass().add(error ? "status-error" : "status-success");
    }

    private void showError(String title, Throwable error) {
        LOGGER.log(Level.SEVERE, title, error);
        showMessage(Alert.AlertType.ERROR, title,
                error.getMessage() == null ? FxMessages.text("login.error.unexpected") : error.getMessage());
    }

    private void showMessage(Alert.AlertType type, String title, String detail) {
        Alert alert = new Alert(type);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(detail);
        alert.showAndWait();
    }

    private static String money(BigDecimal amount) {
        return "LKR " + (amount == null ? BigDecimal.ZERO : amount)
                .setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static void start(Task<?> task, String name) {
        Thread worker = new Thread(task, name);
        worker.setDaemon(true);
        worker.start();
    }
}
