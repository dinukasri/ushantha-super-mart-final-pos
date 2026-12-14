package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.model.Product;
import com.mycompany.easymartpos.model.ProductBatchInventory;
import com.mycompany.easymartpos.model.ProductInput;
import com.mycompany.easymartpos.model.ProductInventory;
import com.mycompany.easymartpos.repository.ProductRepository;
import com.mycompany.easymartpos.service.Authorization;
import com.mycompany.easymartpos.service.Session;
import com.mycompany.easymartpos.util.Money;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

public final class ProductManagementController {
    private static final Logger LOGGER = Logger.getLogger(ProductManagementController.class.getName());
    private static final String STOCK_CHANGE_REASON = "Stock changed from Item Management";
    private final ProductRepository repository = new ProductRepository();
    private List<ProductInventory> displayed = List.of();
    private Integer editingId;
    private BigDecimal editingCurrentStock = BigDecimal.ZERO;
    private BigDecimal editingSellingPrice = BigDecimal.ZERO;

    @FXML private TextField search;
    @FXML private TextField barcode;
    @FXML private TextField name;
    @FXML private ComboBox<CategoryChoice> category;
    @FXML private TextField cost;
    @FXML private TextField price;
    @FXML private TextField retailPrice;
    @FXML private TextField stock;
    @FXML private TextField minimumStock;
    @FXML private DatePicker expiry;
    @FXML private TableView<ProductInventory> table;
    @FXML private TableColumn<ProductInventory, String> barcodeColumn;
    @FXML private TableColumn<ProductInventory, String> nameColumn;
    @FXML private TableColumn<ProductInventory, String> categoryColumn;
    @FXML private TableColumn<ProductInventory, String> sellingColumn;
    @FXML private TableColumn<ProductInventory, String> retailColumn;
    @FXML private TableColumn<ProductInventory, String> stockColumn;
    @FXML private TableColumn<ProductInventory, String> minimumColumn;
    @FXML private TableColumn<ProductInventory, String> expiryColumn;
    @FXML private TableColumn<ProductInventory, String> statusColumn;
    @FXML private Label title;
    @FXML private Label formTitle;
    @FXML private Label stockLabel;
    @FXML private Label barcodeFieldLabel;
    @FXML private Label nameFieldLabel;
    @FXML private Label categoryFieldLabel;
    @FXML private Label costFieldLabel;
    @FXML private Label sellingFieldLabel;
    @FXML private Label retailFieldLabel;
    @FXML private Label minimumFieldLabel;
    @FXML private Label expiryFieldLabel;
    @FXML private Label message;
    @FXML private Button dashboardButton;
    @FXML private Button searchButton;
    @FXML private Button newButton;
    @FXML private Button categoryButton;
    @FXML private Button saveButton;
    @FXML private Button batchesButton;
    @FXML private Button adjustmentButton;
    @FXML private Button archiveButton;
    @FXML private Button deleteButton;

    @FXML
    private void initialize() {
        Authorization.requireAdmin();
        barcodeColumn.setCellValueFactory(value -> text(value.getValue().product().barcode()));
        nameColumn.setCellValueFactory(value -> text(value.getValue().product().name()));
        categoryColumn.setCellValueFactory(value -> text(value.getValue().product().categoryName()));
        sellingColumn.setCellValueFactory(value -> text(money(value.getValue().product().sellingPrice())));
        retailColumn.setCellValueFactory(value -> text(value.getValue().product().retailPrice() == null
                ? "-" : money(value.getValue().product().retailPrice())));
        stockColumn.setCellValueFactory(value -> text(decimal(value.getValue().totalBatchStock())));
        minimumColumn.setCellValueFactory(value -> text(decimal(value.getValue().product().minimumStock())));
        expiryColumn.setCellValueFactory(value -> text(value.getValue().nearestExpiry() == null
                ? "-" : value.getValue().nearestExpiry().toString()));
        statusColumn.setCellValueFactory(value -> text(productStatus(value.getValue())));
        table.getSelectionModel().selectedItemProperty().addListener((observable, oldValue, selected) -> select(selected));
        render();
        loadCategories();
        loadProducts();
    }

    @FXML
    private void returnToDashboard() {
        FxRouter.showDashboard();
    }

    @FXML
    private void loadProducts() {
        searchButton.setDisable(true);
        setMessage(FxMessages.text("products.loading"), false);
        String query = search.getText();
        Task<List<ProductInventory>> task = new Task<>() {
            @Override
            protected List<ProductInventory> call() throws Exception {
                return repository.searchWithBatchInventory(query);
            }
        };
        task.setOnSucceeded(event -> {
            displayed = List.copyOf(task.getValue());
            table.getItems().setAll(displayed);
            searchButton.setDisable(false);
            setMessage(FxMessages.text("products.count") + ": " + displayed.size(), false);
        });
        task.setOnFailed(event -> {
            searchButton.setDisable(false);
            showError(task.getException());
        });
        start(task, "ushanthamart-product-search");
    }

    @FXML
    private void save() {
        CategoryChoice selected = category.getValue();
        if (selected == null) {
            showError(new IllegalArgumentException(FxMessages.text("products.error.categoryRequired")));
            return;
        }
        ProductInput input;
        try {
            BigDecimal requestedStock = Money.parse(stock.getText(), "stock quantity");
            LocalDate expiryDate = expiry.getValue();
            input = new ProductInput(editingId, barcode.getText(), name.getText(), selected.id(),
                    Money.parse(cost.getText(), "cost price"), Money.parse(price.getText(), "selling price"),
                    retailPrice.getText().isBlank() ? null : Money.parse(retailPrice.getText(), "retail / MRP price"),
                    editingId == null ? requestedStock : BigDecimal.ZERO,
                    Money.parse(minimumStock.getText(), "minimum stock"), expiryDate);
            if (requestedStock.signum() < 0) {
                throw new IllegalArgumentException(FxMessages.text("products.error.stockNegative"));
            }
        } catch (Exception exception) {
            showError(exception);
            return;
        }

        BigDecimal requestedStock = Money.parse(stock.getText(), "stock quantity");
        boolean isEditing = editingId != null;
        boolean priceChanged = isEditing && input.sellingPrice().compareTo(editingSellingPrice) != 0;
        int previousId = editingId == null ? 0 : editingId;
        BigDecimal previousStock = editingCurrentStock;
        setBusy(true);
        saveButton.setDisable(true);
        Task<String> task = new Task<>() {
            @Override
            protected String call() throws Exception {
                if (isEditing) {
                    repository.saveWithStockTarget(input, Session.currentUserId(), previousStock,
                            requestedStock, STOCK_CHANGE_REASON);
                } else {
                    repository.save(input, Session.currentUserId());
                }
                String stockNote = isEditing && requestedStock.compareTo(previousStock) != 0
                        ? " " + FxMessages.text("products.stockChanged") : "";
                String priceNote = priceChanged
                        ? " " + FxMessages.text("products.priceChangedNote") : "";
                return FxMessages.text("products.saved") + stockNote + priceNote;
            }
        };
        task.setOnSucceeded(event -> {
            setBusy(false);
            saveButton.setDisable(false);
            setMessage(task.getValue(), false);
            clearForm();
            loadProducts();
        });
        task.setOnFailed(event -> {
            setBusy(false);
            saveButton.setDisable(false);
            showError(task.getException());
            if (previousId != 0) {
                table.getSelectionModel().select(displayed.stream()
                        .filter(row -> row.product().id() == previousId).findFirst().orElse(null));
            }
        });
        start(task, "ushanthamart-product-save");
    }

    @FXML
    private void clearForm() {
        editingId = null;
        editingCurrentStock = BigDecimal.ZERO;
        editingSellingPrice = BigDecimal.ZERO;
        table.getSelectionModel().clearSelection();
        barcode.clear();
        name.clear();
        cost.clear();
        price.clear();
        retailPrice.clear();
        stock.setText("0");
        minimumStock.setText("0");
        expiry.setValue(null);
        stockLabel.setText(FxMessages.text("products.openingStock"));
        batchesButton.setDisable(true);
        archiveButton.setDisable(true);
        deleteButton.setDisable(true);
        if (!category.getItems().isEmpty()) {
            category.getSelectionModel().selectFirst();
        }
    }

    @FXML
    private void addCategory() {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle(FxMessages.text("products.title"));
        dialog.setHeaderText(FxMessages.text("products.newCategory"));
        dialog.setContentText(FxMessages.text("products.categoryName"));
        dialog.showAndWait().ifPresent(entered -> {
            Task<CategoryChoice> task = new Task<>() {
                @Override
                protected CategoryChoice call() throws Exception {
                    int id = repository.addCategory(entered);
                    return new CategoryChoice(id, entered.trim());
                }
            };
            task.setOnSucceeded(event -> {
                category.getItems().add(task.getValue());
                category.setValue(task.getValue());
                setMessage(FxMessages.text("products.categoryAdded"), false);
            });
            task.setOnFailed(event -> showError(task.getException()));
            start(task, "ushanthamart-category-create");
        });
    }

    @FXML
    private void viewBatches() {
        ProductInventory selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            showError(new IllegalArgumentException(FxMessages.text("products.selectProduct")));
            return;
        }
        Task<List<ProductBatchInventory>> task = new Task<>() {
            @Override
            protected List<ProductBatchInventory> call() throws Exception {
                return repository.findBatchInventory(selected.product().id());
            }
        };
        task.setOnSucceeded(event -> showBatches(selected.product().name(), task.getValue()));
        task.setOnFailed(event -> showError(task.getException()));
        start(task, "ushanthamart-product-batches");
    }

    @FXML
    private void openStockAdjustment() {
        ProductInventory selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            FxRouter.openLegacyScreen("stock-adjustment");
        } else {
            FxRouter.openLegacyStockAdjustment(selected.product().id());
        }
    }

    @FXML
    private void archive() {
        if (editingId == null) {
            showError(new IllegalArgumentException(FxMessages.text("products.selectProduct")));
            return;
        }
        if (!confirm(FxMessages.text("products.archiveConfirm"))) {
            return;
        }
        int id = editingId;
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() throws Exception {
                repository.archive(id);
                return null;
            }
        };
        task.setOnSucceeded(event -> {
            clearForm();
            loadProducts();
        });
        task.setOnFailed(event -> showError(task.getException()));
        start(task, "ushanthamart-product-archive");
    }

    @FXML
    private void deleteSelected() {
        if (editingId == null) {
            showError(new IllegalArgumentException(FxMessages.text("products.selectProduct")));
            return;
        }
        ProductInventory selected = table.getSelectionModel().getSelectedItem();
        String productName = selected == null ? name.getText() : selected.product().name();
        if (!confirm(FxMessages.text("products.deleteConfirm") + " " + productName)) {
            return;
        }
        int id = editingId;
        Task<Boolean> task = new Task<>() {
            @Override
            protected Boolean call() throws Exception {
                return repository.deleteIfUnused(id);
            }
        };
        task.setOnSucceeded(event -> {
            if (task.getValue()) {
                clearForm();
                loadProducts();
            } else if (confirm(FxMessages.text("products.archiveInstead"))) {
                archive();
            }
        });
        task.setOnFailed(event -> showError(task.getException()));
        start(task, "ushanthamart-product-delete");
    }

    private void loadCategories() {
        Task<List<CategoryChoice>> task = new Task<>() {
            @Override
            protected List<CategoryChoice> call() throws Exception {
                repository.ensureDefaultCategories();
                try (Connection connection = com.mycompany.easymartpos.DBConnection.getConnection();
                     PreparedStatement statement = connection.prepareStatement(
                             "SELECT category_id, category_name FROM categories ORDER BY category_name");
                     ResultSet rows = statement.executeQuery()) {
                    List<CategoryChoice> values = new ArrayList<>();
                    while (rows.next()) {
                        values.add(new CategoryChoice(rows.getInt(1), rows.getString(2)));
                    }
                    return values;
                }
            }
        };
        task.setOnSucceeded(event -> {
            category.getItems().setAll(task.getValue());
            if (!category.getItems().isEmpty()) {
                category.getSelectionModel().selectFirst();
            }
        });
        task.setOnFailed(event -> showError(task.getException()));
        start(task, "ushanthamart-category-load");
    }

    private void select(ProductInventory inventory) {
        if (inventory == null) {
            editingId = null;
            batchesButton.setDisable(true);
            archiveButton.setDisable(true);
            deleteButton.setDisable(true);
            return;
        }
        Product item = inventory.product();
        editingId = item.id();
        barcode.setText(item.barcode());
        name.setText(item.name());
        cost.setText(decimal(item.costPrice()));
        price.setText(decimal(item.sellingPrice()));
        retailPrice.setText(item.retailPrice() == null ? "" : decimal(item.retailPrice()));
        minimumStock.setText(decimal(item.minimumStock()));
        expiry.setValue(item.expiryDate());
        editingCurrentStock = inventory.totalBatchStock();
        editingSellingPrice = item.sellingPrice();
        stock.setText(decimal(editingCurrentStock));
        stockLabel.setText(FxMessages.text("products.stockQuantity"));
        category.getItems().stream().filter(option -> option.id() == item.categoryId()).findFirst().ifPresent(category::setValue);
        batchesButton.setDisable(false);
        archiveButton.setDisable(!item.active());
        deleteButton.setDisable(false);
    }

    private void showBatches(String productName, List<ProductBatchInventory> batches) {
        TableView<ProductBatchInventory> batchTable = new TableView<>();
        addBatchColumn(batchTable, "products.batch.id", row -> Integer.toString(row.batchId()), 70);
        addBatchColumn(batchTable, "products.batch.source", ProductBatchInventory::sourceType, 100);
        addBatchColumn(batchTable, "products.batch.cost", row -> money(row.costPrice()), 100);
        addBatchColumn(batchTable, "products.batch.selling", row -> money(row.sellingPrice()), 100);
        addBatchColumn(batchTable, "products.batch.retail", row -> row.retailPrice() == null ? "-" : money(row.retailPrice()), 100);
        addBatchColumn(batchTable, "products.batch.expiry", row -> row.expiryDate() == null ? "-" : row.expiryDate().toString(), 110);
        addBatchColumn(batchTable, "products.batch.quantity", row -> decimal(row.quantityAvailable()), 100);
        addBatchColumn(batchTable, "products.batch.status", row -> row.active() ? "ACTIVE" : "INACTIVE", 100);
        batchTable.getItems().setAll(batches);
        VBox content = new VBox(10, batchTable);
        content.setPadding(new Insets(14));
        Stage dialog = new Stage();
        dialog.initOwner(table.getScene().getWindow());
        dialog.initModality(Modality.WINDOW_MODAL);
        dialog.setTitle(FxMessages.text("products.batch.title") + " — " + productName);
        dialog.setScene(new javafx.scene.Scene(content, 820, 420));
        dialog.getScene().getStylesheets().addAll(table.getScene().getStylesheets());
        dialog.showAndWait();
    }

    private <T> void addBatchColumn(TableView<ProductBatchInventory> table,
            String titleKey, java.util.function.Function<ProductBatchInventory, String> mapper, double width) {
        TableColumn<ProductBatchInventory, String> column = new TableColumn<>(FxMessages.text(titleKey));
        column.setPrefWidth(width);
        column.setCellValueFactory(value -> text(mapper.apply(value.getValue())));
        table.getColumns().add(column);
    }

    private void render() {
        if (title == null) {
            return;
        }
        title.setText(FxMessages.text("products.title"));
        formTitle.setText(FxMessages.text("products.formTitle"));
        stockLabel.setText(FxMessages.text(editingId == null ? "products.openingStock" : "products.stockQuantity"));
        barcodeFieldLabel.setText(FxMessages.text("products.field.barcode"));
        nameFieldLabel.setText(FxMessages.text("products.field.name"));
        categoryFieldLabel.setText(FxMessages.text("products.field.category"));
        costFieldLabel.setText(FxMessages.text("products.field.cost"));
        sellingFieldLabel.setText(FxMessages.text("products.field.selling"));
        retailFieldLabel.setText(FxMessages.text("products.field.retail"));
        minimumFieldLabel.setText(FxMessages.text("products.field.minimum"));
        expiryFieldLabel.setText(FxMessages.text("products.field.expiry"));
        dashboardButton.setText(FxMessages.text("nav.dashboard"));
        search.setPromptText(FxMessages.text("products.search.prompt"));
        barcode.setPromptText(FxMessages.text("products.field.barcode"));
        name.setPromptText(FxMessages.text("products.field.name"));
        cost.setPromptText(FxMessages.text("products.field.cost"));
        price.setPromptText(FxMessages.text("products.field.selling"));
        retailPrice.setPromptText(FxMessages.text("products.field.retail"));
        stock.setPromptText(FxMessages.text("products.field.stock"));
        minimumStock.setPromptText(FxMessages.text("products.field.minimum"));
        searchButton.setText(FxMessages.text("products.search"));
        newButton.setText(FxMessages.text("products.new"));
        categoryButton.setText(FxMessages.text("products.newCategory"));
        saveButton.setText(FxMessages.text("products.save"));
        batchesButton.setText(FxMessages.text("products.viewBatches"));
        adjustmentButton.setText(FxMessages.text("products.stockAdjustment"));
        archiveButton.setText(FxMessages.text("products.archive"));
        deleteButton.setText(FxMessages.text("products.delete"));
        barcodeColumn.setText(FxMessages.text("products.column.barcode"));
        nameColumn.setText(FxMessages.text("products.column.name"));
        categoryColumn.setText(FxMessages.text("products.column.category"));
        sellingColumn.setText(FxMessages.text("products.column.selling"));
        retailColumn.setText(FxMessages.text("products.column.retail"));
        stockColumn.setText(FxMessages.text("products.column.stock"));
        minimumColumn.setText(FxMessages.text("products.column.minimum"));
        expiryColumn.setText(FxMessages.text("products.column.expiry"));
        statusColumn.setText(FxMessages.text("products.column.status"));
    }

    private boolean confirm(String detail) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, detail, ButtonType.OK, ButtonType.CANCEL);
        alert.setTitle(FxMessages.text("products.title"));
        alert.setHeaderText(null);
        return alert.showAndWait().orElse(ButtonType.CANCEL) == ButtonType.OK;
    }

    private void setMessage(String value, boolean error) {
        message.setText(value);
        message.getStyleClass().removeAll("status-error", "status-success");
        message.getStyleClass().add(error ? "status-error" : "status-success");
    }

    private void setBusy(boolean busy) {
        search.setDisable(busy);
        table.setDisable(busy);
        barcode.setDisable(busy);
        name.setDisable(busy);
        category.setDisable(busy);
        cost.setDisable(busy);
        price.setDisable(busy);
        retailPrice.setDisable(busy);
        stock.setDisable(busy);
        minimumStock.setDisable(busy);
        expiry.setDisable(busy);
        categoryButton.setDisable(busy);
        batchesButton.setDisable(busy || editingId == null);
        adjustmentButton.setDisable(busy);
        archiveButton.setDisable(busy || editingId == null);
        deleteButton.setDisable(busy || editingId == null);
        newButton.setDisable(busy);
        searchButton.setDisable(busy);
    }

    private void showError(Throwable error) {
        LOGGER.log(Level.SEVERE, "Product management operation failed.", error);
        String detail = error.getMessage() == null ? FxMessages.text("login.error.unexpected") : error.getMessage();
        setMessage(detail, true);
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle(FxMessages.text("products.title"));
        alert.setHeaderText(null);
        alert.setContentText(detail);
        alert.showAndWait();
    }

    private static javafx.beans.property.StringProperty text(String value) {
        return new SimpleStringProperty(value == null ? "" : value);
    }

    private static String productStatus(ProductInventory inventory) {
        Product product = inventory.product();
        if (!product.active()) {
            return "ARCHIVED";
        }
        if (inventory.totalBatchStock().signum() == 0) {
            return "OUT OF STOCK";
        }
        if (inventory.totalBatchStock().compareTo(product.minimumStock()) <= 0) {
            return "LOW STOCK";
        }
        return "ACTIVE";
    }

    private static String decimal(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private static String money(BigDecimal value) {
        return "LKR " + (value == null ? BigDecimal.ZERO : value)
                .setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static void start(Task<?> task, String name) {
        Thread worker = new Thread(task, name);
        worker.setDaemon(true);
        worker.start();
    }

    private record CategoryChoice(int id, String name) {
        @Override public String toString() { return name; }
    }
}
