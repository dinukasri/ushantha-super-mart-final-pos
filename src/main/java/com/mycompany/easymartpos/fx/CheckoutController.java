package com.mycompany.easymartpos.fx;

import com.mycompany.easymartpos.model.BatchAllocation;
import com.mycompany.easymartpos.model.BatchResolution;
import com.mycompany.easymartpos.model.BatchResolutionStatus;
import com.mycompany.easymartpos.model.BatchStock;
import com.mycompany.easymartpos.model.CartItem;
import com.mycompany.easymartpos.model.CashierShift;
import com.mycompany.easymartpos.model.CustomerChoice;
import com.mycompany.easymartpos.model.PaymentMethod;
import com.mycompany.easymartpos.model.PaymentPart;
import com.mycompany.easymartpos.model.PaymentRequest;
import com.mycompany.easymartpos.model.Product;
import com.mycompany.easymartpos.model.ReceiptData;
import com.mycompany.easymartpos.model.SaleResult;
import com.mycompany.easymartpos.repository.CustomerRepository;
import com.mycompany.easymartpos.repository.ProductRepository;
import com.mycompany.easymartpos.service.Authorization;
import com.mycompany.easymartpos.service.BatchResolver;
import com.mycompany.easymartpos.service.CheckoutCalculator;
import com.mycompany.easymartpos.service.LoyaltyCardService;
import com.mycompany.easymartpos.service.LoyaltyPointCalculator;
import com.mycompany.easymartpos.service.PromotionService;
import com.mycompany.easymartpos.service.ReceiptService;
import com.mycompany.easymartpos.service.SalesService;
import com.mycompany.easymartpos.service.Session;
import com.mycompany.easymartpos.service.ShiftService;
import com.mycompany.easymartpos.util.Money;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import javafx.application.Platform;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ChoiceDialog;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCodeCombination;
import javafx.scene.input.KeyCombination;
import javafx.scene.layout.VBox;

/** JavaFX checkout screen. Stock, promotions, payment validation and sale writes stay in existing services. */
public final class CheckoutController {
    private static final Logger LOGGER = Logger.getLogger(CheckoutController.class.getName());
    private static final List<HeldSale> HELD_SALES = new ArrayList<>();
    private static final BigDecimal ONE = BigDecimal.ONE;

    private final ProductRepository products = new ProductRepository();
    private final CustomerRepository customers = new CustomerRepository();
    private final BatchResolver batches = new BatchResolver();
    private final PromotionService promotions = new PromotionService();
    private final SalesService sales = new SalesService();
    private final ReceiptService receipts = new ReceiptService();
    private final ShiftService shifts = new ShiftService();
    private final List<CartItem> cart = new ArrayList<>();
    private List<CustomerChoice> customerChoices = List.of();
    private CustomerChoice walkIn;
    private Product selectedProduct;
    private PaymentMethod paymentMethod = PaymentMethod.CASH;
    private int appliedRedemptionPoints;
    private boolean busy;
    private boolean selectingCustomer;
    private boolean focusBarcodeAfterRefresh;
    private Runnable saleCompleted = () -> { };

    @FXML private Label title, invoiceLabel, productLabel, quantityLabel, barcodeLabel, customerLabel;
    @FXML private Label selectedCustomerLabel, cartTitle, cartHint, discountLabel, subtotal, savings;
    @FXML private Label paymentTitle, paymentDetailsTitle, splitHint, change, totalLabel, grandTotal, status;
    @FXML private Label pointsLabel, pointsBalance, redemption;
    @FXML private Button dashboardButton, addButton, decreaseButton, increaseButton, removeButton;
    @FXML private Button applyDiscountButton, cashMode, cardMode, transferMode, splitMode, redeemButton, exactButton;
    @FXML private Button holdButton, recallButton, completeButton;
    @FXML private ComboBox<Product> productChoice;
    @FXML private ComboBox<CustomerChoice> customerChoice;
    @FXML private TextField quantity, barcode, customerSearch, discount, tendered, cardReference, cardBank;
    @FXML private TextField transferReference, transferBank, cashPart, cardPart, cardPartReference, cardPartBank;
    @FXML private TextField transferPart, transferPartReference, transferPartBank, redeemPoints;
    @FXML private javafx.scene.layout.VBox paymentDetails, loyaltySection;
    @FXML private TableView<CartItem> cartTable;
    @FXML private TableColumn<CartItem, String> nameColumn, quantityColumn, priceColumn, promotionColumn, totalColumn;

    @FXML
    private void initialize() {
        Authorization.requireCheckout();
        nameColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().productName()));
        quantityColumn.setCellValueFactory(cell -> new SimpleStringProperty(quantityText(cell.getValue().quantity())));
        priceColumn.setCellValueFactory(cell -> new SimpleStringProperty(money(cell.getValue().finalUnitPrice())));
        promotionColumn.setCellValueFactory(cell -> new SimpleStringProperty(cell.getValue().promotionLabel()));
        totalColumn.setCellValueFactory(cell -> new SimpleStringProperty(money(cell.getValue().subtotal())));
        productChoice.setItems(FXCollections.observableArrayList());
        customerChoice.setItems(FXCollections.observableArrayList());
        loyaltySection.setVisible(false);
        loyaltySection.setManaged(false);
        discount.setDisable(!Authorization.isAllowed(Authorization.Permission.ADMINISTRATION));
        applyDiscountButton.setDisable(discount.isDisabled());
        cashPart.setText("0.00");
        cardPart.setText("0.00");
        transferPart.setText("0.00");
        customerSearch.textProperty().addListener((observable, oldValue, newValue) -> {
            if (!selectingCustomer) {
                CustomerChoice selected = customerChoice.getValue();
                if (selected != null && !selected.name().equals(newValue)) {
                    customerChoice.getSelectionModel().clearSelection();
                    appliedRedemptionPoints = 0;
                    redeemPoints.clear();
                    refreshLoyalty();
                }
            }

            filterCustomers(newValue);
        });
        productChoice.getEditor().textProperty().addListener((observable, oldValue, newValue) -> {
            if (selectedProduct != null && !selectedProduct.name().equals(newValue)) selectedProduct = null;
        });
        tendered.textProperty().addListener((observable, oldValue, newValue) -> updateChange());
        discount.setOnAction(event -> applyDiscount());
        quantity.setOnAction(event -> applyQuantity());
        render();
        showPaymentFields();
        setBusy(true);
        runTask(new Task<InitialData>() {
            @Override protected InitialData call() throws Exception {
                customers.ensureWalkInCustomer();
                return new InitialData(customers.list());
            }

        }, data -> {
            customerChoices = data.customers();
            walkIn = customerChoices.stream().filter(choice -> "walk-in customer".equalsIgnoreCase(choice.name().trim()))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Walk-in Customer is missing."));
            customerChoice.getItems().setAll(customerChoices);
            selectChoice(walkIn);
            setStatus(text("checkout.ready"), false);
            installShortcuts();
            setBusy(false);
            Platform.runLater(() -> barcode.requestFocus());
        }, this::finishBusyError);
    }

    void setSaleCompletedListener(Runnable listener) {
        saleCompleted = listener == null ? () -> { } : listener;
    }

    @FXML private void closeCheckout() {
        if (paymentDetails.getScene() != null) paymentDetails.getScene().getWindow().hide();
    }

    @FXML
    private void scanBarcode() {
        String code = barcode.getText().trim();
        if (code.isEmpty()) return;
        setBusy(true);
        runTask(new Task<Product>() {
            @Override protected Product call() throws Exception {
                List<Product> matches = products.search(code);
                return matches.stream().filter(item -> item.active() && code.equalsIgnoreCase(item.barcode())).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(text("checkout.productNotFound") + " " + code));
            }
        }, product -> {
            productChoice.getItems().setAll(product);
            chooseProduct(product);
            barcode.setText(product.barcode());
            quantity.requestFocus();
            quantity.selectAll();
            setStatus(product.stockQuantity().compareTo(product.minimumStock()) <= 0
                    ? text("checkout.lowStock") + " " + product.name() + " — " + text("checkout.enterQuantity")
                    : product.name() + " — " + text("checkout.enterQuantity"), false);
            setBusy(false);
        }, this::finishBusyError);
    }

    @FXML
    private void selectProduct() {
        if (busy) return;
        String query = productChoice.getEditor().getText().trim();
        if (query.isEmpty()) return;
        setBusy(true);
        runTask(new Task<List<Product>>() {
            @Override protected List<Product> call() throws Exception { return products.search(query); }
        }, matches -> {
            List<Product> active = matches.stream().filter(Product::active).toList();
            productChoice.getItems().setAll(active);
            Optional<Product> exact = active.stream().filter(item -> item.barcode().equalsIgnoreCase(query)
                    || item.name().equalsIgnoreCase(query)).findFirst();
            if (exact.isPresent()) {
                chooseProduct(exact.get());
                setBusy(false);
            } else if (active.isEmpty()) {
                finishBusyError(new IllegalArgumentException(text("checkout.noProducts")));
            } else {
                ChoiceDialog<Product> dialog = new ChoiceDialog<>(active.get(0), active);
                dialog.setTitle(text("checkout.productSearch"));
                dialog.setHeaderText(text("checkout.chooseProduct"));
                dialog.setContentText(text("checkout.product"));
                Optional<Product> choice = dialog.showAndWait();
                choice.ifPresent(this::chooseProduct);
                setBusy(false);
            }
        }, this::finishBusyError);
    }

    @FXML
    private void addSelectedProduct() {
        if (busy) return;
        Product product = selectedProduct;
        if (product == null) {
            setStatus(text("checkout.selectProduct"), true);
            productChoice.getEditor().requestFocus();
            return;
        }
        final BigDecimal requested;
        try {
            requested = new BigDecimal(quantity.getText().trim());
            if (requested.signum() <= 0) throw new IllegalArgumentException(text("checkout.quantityPositive"));
        } catch (NumberFormatException exception) {
            setStatus(text("checkout.quantityInvalid"), true);
            quantity.requestFocus();
            return;
        }
        CartItem preferred = cartTable.getSelectionModel().getSelectedItem();
        CartItem excluded = preferred != null && preferred.productId() == product.id() ? preferred : null;
        setBusy(true);
        runTask(new Task<BatchResolution>() {
            @Override protected BatchResolution call() throws Exception { return batches.resolve(product.id(), requested); }
        }, resolution -> {
            try {
                if (resolution.status() == BatchResolutionStatus.NO_STOCK) {
                    finishBusyError(insufficient(resolution));
                    return;
                }
                if (excluded != null) {
                    completeAdd(product, requested, excluded.ourPrice(), excluded);
                } else {
                    List<PriceOption> options = priceOptions(effectiveBatches(resolution.sellableBatches(), reservedByBatch(null)));
                    if (options.isEmpty()) {
                        finishBusyError(new IllegalArgumentException(text("checkout.noStock")));
                    } else if (options.size() == 1) {
                        completeAdd(product, requested, options.get(0).sellingPrice(), lineForPrice(product.id(), options.get(0).sellingPrice()));
                    } else {
                        choosePrice(options).ifPresentOrElse(
                                option -> completeAdd(product, requested, option.sellingPrice(), lineForPrice(product.id(), option.sellingPrice())),
                                () -> setBusy(false));
                    }
                }
            } catch (RuntimeException exception) {
                finishBusyError(exception);
            }
        }, this::finishBusyError);
    }

    private void completeAdd(Product product, BigDecimal requested, BigDecimal price, CartItem existing) {
        BigDecimal newQuantity = requested.add(existing == null ? BigDecimal.ZERO : existing.quantity());
        runTask(new Task<BatchResolution>() {
            @Override protected BatchResolution call() throws Exception {
                return effectiveResolution(product.id(), newQuantity, price, existing);
            }
        }, resolution -> {
            if (!resolution.hasSufficientStock()) {
                finishBusyError(new IllegalArgumentException(text("checkout.onlyAvailableAtPrice")
                        .formatted(quantityText(resolution.availableQuantity()), money(price))));
                return;
            }
            if (resolution.allocations().isEmpty()) {
                finishBusyError(new IllegalStateException(text("checkout.batchPlanMissing")));
                return;
            }
            if (existing == null) cart.add(new CartItem(product, newQuantity, price,
                    resolution.allocations().get(0).retailPrice(), resolution.allocations()));
            else existing.updateQuantityAndBatchAllocations(newQuantity, resolution.allocations());
            productChoice.getEditor().clear();
            selectedProduct = null;
            barcode.clear();
            quantity.setText("1");
            focusBarcodeAfterRefresh = true;
            refreshCart();
        }, this::finishBusyError);
    }

    @FXML
    private void applyQuantity() {
        if (selectedProduct != null) {
            addSelectedProduct();
            return;
        }
        CartItem selected = cartTable.getSelectionModel().getSelectedItem();
        if (selected == null) {
            setStatus(text("checkout.selectCartLine"), true);
            return;
        }
        final BigDecimal newQuantity;
        try {
            newQuantity = new BigDecimal(quantity.getText().trim());
            if (newQuantity.signum() <= 0) throw new IllegalArgumentException(text("checkout.quantityPositive"));
        } catch (NumberFormatException exception) {
            setStatus(text("checkout.quantityInvalid"), true);
            return;
        }
        replan(selected, newQuantity);
    }

    @FXML private void increaseQuantity() { changeQuantity(1); }
    @FXML private void decreaseQuantity() { changeQuantity(-1); }

    private void changeQuantity(int direction) {
        CartItem item = cartTable.getSelectionModel().getSelectedItem();
        if (item == null || busy) return;
        BigDecimal next = direction > 0 ? item.quantity().add(ONE) : item.quantity().subtract(ONE);
        if (next.signum() <= 0) return;
        replan(item, next);
    }

    private void replan(CartItem item, BigDecimal newQuantity) {
        setBusy(true);
        runTask(new Task<BatchResolution>() {
            @Override protected BatchResolution call() throws Exception {
                return effectiveResolution(item.productId(), newQuantity, item.ourPrice(), item);
            }
        }, resolution -> {
            if (!resolution.hasSufficientStock()) {
                finishBusyError(new IllegalArgumentException(text("checkout.onlyAvailableAtPrice")
                        .formatted(quantityText(resolution.availableQuantity()), money(item.ourPrice()))));
                return;
            }
            item.updateQuantityAndBatchAllocations(newQuantity, resolution.allocations());
            refreshCart();
            quantity.setText(quantityText(newQuantity));
        }, this::finishBusyError);
    }

    @FXML
    private void removeSelected() {
        CartItem item = cartTable.getSelectionModel().getSelectedItem();
        if (item != null && !busy) {
            cart.remove(item);
            refreshCart();
        }
    }

    @FXML
    private void selectCustomer() {
        if (selectingCustomer) return;
        CustomerChoice selected = customerChoice.getValue();
        if (selected == null) return;
        selectingCustomer = true;
        customerSearch.setText(selected.name());
        selectingCustomer = false;
        appliedRedemptionPoints = 0;
        redeemPoints.clear();
        refreshLoyalty();
        refreshCart();
    }

    @FXML
    private void resolveCustomer() {
        String input = customerSearch.getText().trim();
        if (input.isEmpty()) {
            selectChoice(walkIn);
            refreshCart();
            return;
        }
        setBusy(true);
        runTask(new Task<CustomerChoice>() {
            @Override protected CustomerChoice call() throws Exception {
                if (input.toUpperCase(java.util.Locale.ROOT).startsWith("ITHIRI")) {
                    LoyaltyCardService.CardLookup card = new LoyaltyCardService().lookupCard(input)
                            .orElseThrow(() -> new IllegalArgumentException(text("checkout.cardNotFound")));
                    if ("BLOCKED".equalsIgnoreCase(card.status())) throw new IllegalArgumentException(text("checkout.cardBlocked"));
                    if (card.customerId() == null) throw new IllegalArgumentException(text("checkout.cardUnassigned"));
                    return customerChoices.stream().filter(customer -> customer.id() == card.customerId()).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException(text("checkout.customerInactive")));
                }
                List<CustomerChoice> matches = customerChoices.stream().filter(customer ->
                        customer.name().equalsIgnoreCase(input) || customer.isExactPhoneLookup(input)).toList();
                if (matches.size() == 1) return matches.get(0);
                throw new IllegalArgumentException(matches.isEmpty() ? text("checkout.customerNotFound") : text("checkout.customerAmbiguous"));
            }
        }, choice -> {
            selectChoice(choice);
            refreshCart();
        }, this::finishBusyError);
    }

    @FXML
    private void applyDiscount() {
        if (!Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)) {
            setStatus(text("checkout.discountAdmin"), true);
            return;
        }
        try {
            BigDecimal amount = CheckoutCalculator.discountAmount(discount.getText(), CheckoutCalculator.subtotal(cart));
            CheckoutCalculator.total(CheckoutCalculator.subtotal(cart), amount);
            updateTotals();
            setStatus(text("checkout.discountApplied"), false);
        } catch (IllegalArgumentException exception) {
            setStatus(exception.getMessage(), true);
        }
    }

    @FXML private void chooseCash() { setPaymentMethod(PaymentMethod.CASH); }
    @FXML private void chooseCard() { setPaymentMethod(PaymentMethod.CARD); }
    @FXML private void chooseTransfer() { setPaymentMethod(PaymentMethod.TRANSFER); }
    @FXML private void chooseSplit() { setPaymentMethod(PaymentMethod.SPLIT); }

    private void setPaymentMethod(PaymentMethod method) {
        paymentMethod = method;
        showPaymentFields();
    }

    private void showPaymentFields() {
        cashMode.getStyleClass().setAll("button", paymentMethod == PaymentMethod.CASH ? "primary-button" : "secondary-button");
        cardMode.getStyleClass().setAll("button", paymentMethod == PaymentMethod.CARD ? "primary-button" : "secondary-button");
        transferMode.getStyleClass().setAll("button", paymentMethod == PaymentMethod.TRANSFER ? "primary-button" : "secondary-button");
        splitMode.getStyleClass().setAll("button", paymentMethod == PaymentMethod.SPLIT ? "primary-button" : "secondary-button");
        paymentDetailsTitle.setText(text(switch (paymentMethod) {
            case CASH -> "checkout.cashTendered";
            case CARD -> "checkout.cardReference";
            case TRANSFER -> "checkout.transferReference";
            case SPLIT -> "checkout.splitHint";
        }));
        setVisible(tendered, paymentMethod == PaymentMethod.CASH);
        setVisible(change, paymentMethod == PaymentMethod.CASH);
        setVisible(cardReference, paymentMethod == PaymentMethod.CARD);
        setVisible(cardBank, paymentMethod == PaymentMethod.CARD);
        setVisible(transferReference, paymentMethod == PaymentMethod.TRANSFER);
        setVisible(transferBank, paymentMethod == PaymentMethod.TRANSFER);
        paymentDetails.getChildren().stream().filter(node -> node instanceof javafx.scene.layout.HBox).forEach(node -> {
            node.setVisible(paymentMethod == PaymentMethod.CASH);
            node.setManaged(paymentMethod == PaymentMethod.CASH);
        });
        setVisible(splitHint, paymentMethod == PaymentMethod.SPLIT);
        setVisible(cashPart, paymentMethod == PaymentMethod.SPLIT);
        setVisible(cardPart, paymentMethod == PaymentMethod.SPLIT);
        setVisible(cardPartReference, paymentMethod == PaymentMethod.SPLIT);
        setVisible(cardPartBank, paymentMethod == PaymentMethod.SPLIT);
        setVisible(transferPart, paymentMethod == PaymentMethod.SPLIT);
        setVisible(transferPartReference, paymentMethod == PaymentMethod.SPLIT);
        setVisible(transferPartBank, paymentMethod == PaymentMethod.SPLIT);
        paymentDetailsTitle.setManaged(true);
        updateChange();
    }

    @FXML private void tenderExact() { tender(totalAfterRedemption()); }
    @FXML private void tender500() { tender(BigDecimal.valueOf(500)); }
    @FXML private void tender1000() { tender(BigDecimal.valueOf(1000)); }
    @FXML private void tender2000() { tender(BigDecimal.valueOf(2000)); }
    @FXML private void tender5000() { tender(BigDecimal.valueOf(5000)); }

    private void tender(BigDecimal amount) {
        tendered.setText(amount.setScale(2, RoundingMode.HALF_UP).toPlainString());
        tendered.requestFocus();
        tendered.selectAll();
        updateChange();
    }

    private void updateChange() {
        if (change == null || paymentMethod != PaymentMethod.CASH) return;
        try {
            BigDecimal paid = new BigDecimal(tendered.getText().trim());
            change.setText(text("checkout.change") + ": " + money(paid.subtract(totalAfterRedemption()).max(Money.zero())));
        } catch (IllegalArgumentException exception) {
            change.setText(text("checkout.change") + ": " + money(Money.zero()));
            if (!discount.getText().isBlank()) setStatus(exception.getMessage(), true);
        }
    }

    @FXML
    private void redeemPoints() {
        CustomerChoice customer = selectedCustomer();
        if (customer == null || !customer.loyaltyCustomer()) {
            setStatus(text("checkout.selectLoyaltyCustomer"), true);
            return;
        }
        if (customer.loyaltyPoints() < 100) {
            setStatus(text("checkout.minimumPoints"), true);
            return;
        }
        try {
            String entered = redeemPoints.getText().trim();
            if (!entered.matches("\\d+")) throw new IllegalArgumentException(text("checkout.pointsWhole"));
            int requested = Integer.parseInt(entered);
            int allowed = LoyaltyPointCalculator.redeemedPoints(customer.loyaltyPoints(), totalAfterDiscount(), requested);
            if (allowed != requested) throw new IllegalArgumentException(text("checkout.maximumPoints") + " " + allowed);
            appliedRedemptionPoints = requested;
            redemption.setText("-" + money(BigDecimal.valueOf(requested)));
            updateTotals();
        } catch (NumberFormatException exception) {
            setStatus(text("checkout.pointsWhole"), true);
        } catch (IllegalArgumentException exception) {
            setStatus(exception.getMessage(), true);
        }
    }

    @FXML
    private void holdSale() {
        if (cart.isEmpty() || busy) {
            setStatus(text("checkout.cartEmpty"), true);
            return;
        }
        CustomerChoice customer = selectedCustomer();
        List<HeldLine> lines = cart.stream().map(item -> new HeldLine(item.productId(), item.quantity(), item.ourPrice(),
                item.retailPrice(), item.batchAllocations())).toList();
        synchronized (HELD_SALES) {
            HELD_SALES.add(new HeldSale(customer == null ? walkIn.id() : customer.id(), discount.getText(), lines,
                    LocalDateTime.now()));
        }
        cart.clear();
        discount.clear();
        appliedRedemptionPoints = 0;
        redeemPoints.clear();
        resetPaymentFields();
        selectChoice(walkIn);
        refreshCart();
        setStatus(text("checkout.saleHeld"), false);
    }

    @FXML
    private void recallSale() {
        List<HeldSale> held;
        synchronized (HELD_SALES) { held = List.copyOf(HELD_SALES); }
        if (held.isEmpty()) {
            setStatus(text("checkout.noHeldSales"), true);
            return;
        }
        ChoiceDialog<HeldSale> dialog = new ChoiceDialog<>(held.get(held.size() - 1), held);
        dialog.setTitle(text("checkout.recall"));
        dialog.setHeaderText(text("checkout.chooseHeldSale"));
        dialog.setContentText(text("checkout.heldSale"));
        Optional<HeldSale> selected = dialog.showAndWait();
        if (selected.isEmpty() || busy) return;
        HeldSale sale = selected.get();
        setBusy(true);
        runTask(new Task<List<CartItem>>() {
            @Override protected List<CartItem> call() throws Exception {
                if (customerChoices.stream().noneMatch(choice -> choice.id() == sale.customerId()))
                    throw new IllegalArgumentException(text("checkout.heldCustomerUnavailable"));
                List<CartItem> restored = new ArrayList<>();
                for (HeldLine line : sale.lines()) {
                    Product product = products.findActiveById(line.productId())
                            .orElseThrow(() -> new IllegalArgumentException(text("checkout.heldProductUnavailable")));
                    restored.add(new CartItem(product, line.quantity(), line.price(), line.retailPrice(), line.allocations()));
                }
                return restored;
            }
        }, restored -> {
            cart.clear();
            cart.addAll(restored);
            customerChoices.stream().filter(choice -> choice.id() == sale.customerId()).findFirst().ifPresent(this::selectChoice);
            discount.setText(sale.discount());
            synchronized (HELD_SALES) { HELD_SALES.remove(sale); }
            refreshCart();
            setStatus(text("checkout.saleRecalled"), false);
        }, this::finishBusyError);
    }

    @FXML
    private void completeSale() {
        if (busy) return;
        if (cart.isEmpty()) {
            setStatus(text("checkout.cartEmpty"), true);
            return;
        }
        final CustomerChoice customer;
        final int redemptionPoints = appliedRedemptionPoints;
        try {
            customer = selectedCustomer();
            if (customer == null && (customerSearch.getText().isBlank())) {
                // Empty customer input is intentionally committed as the persisted walk-in customer.
            } else if (customer == null) {
                throw new IllegalArgumentException(text("checkout.selectValidCustomer"));
            }
        } catch (RuntimeException exception) {
            setStatus(exception.getMessage(), true);
            return;
        }
        CustomerChoice saleCustomer = customer == null ? walkIn : customer;
        List<CartItem> saleCart = new ArrayList<>(cart);
        PaymentForm paymentForm = new PaymentForm(paymentMethod, tendered.getText(), cardReference.getText(),
                cardBank.getText(), transferReference.getText(), transferBank.getText(),
                cashPart.getText(), cardPart.getText(), cardPartReference.getText(), cardPartBank.getText(),
                transferPart.getText(), transferPartReference.getText(), transferPartBank.getText(),
                discount.getText());
        setBusy(true);
        setStatus(text("checkout.completing"), false);
        runTask(new Task<SaleResult>() {
            @Override protected SaleResult call() throws Exception {
                promotions.applyEligiblePromotions(saleCart, saleCustomer, LocalDateTime.now());
                BigDecimal promoSubtotal = CheckoutCalculator.subtotal(saleCart);
                BigDecimal verifiedDiscount = Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)
                        ? CheckoutCalculator.discountAmount(paymentForm.discount(), promoSubtotal) : Money.zero();
                BigDecimal payable = CheckoutCalculator.total(promoSubtotal, verifiedDiscount)
                        .subtract(BigDecimal.valueOf(redemptionPoints));
                PaymentRequest payment = buildPayment(paymentForm, payable);
                int shiftId;
                if ("CASHIER".equals(Session.currentRole())) {
                    shiftId = shifts.requireOpenShiftIdForCurrentCashier();
                } else {
                    Optional<CashierShift> openShift = shifts.currentOpenShiftForCurrentUser();
                    shiftId = openShift.map(CashierShift::shiftId).orElse(0);
                }
                String placeholderInvoice = "TMP-" + Session.currentUserId() + "-" + System.nanoTime();
                return sales.completeSale(placeholderInvoice, saleCustomer.id(), Session.currentUserId(), saleCart,
                        verifiedDiscount, payment, shiftId == 0 ? null : shiftId, redemptionPoints);
            }
        }, result -> {
            cart.clear();
            discount.clear();
            appliedRedemptionPoints = 0;
            redeemPoints.clear();
            resetPaymentFields();
            selectChoice(walkIn);
            refreshCart();
            setStatus(text("checkout.saleCompleted") + " " + result.invoiceNumber(), false);
            reloadCustomersAfterSale();
            saleCompleted.run();
            loadCommittedReceipt(result);
        }, this::finishBusyError);
    }

    private PaymentRequest buildPayment(PaymentForm form, BigDecimal total) {
        return switch (form.method()) {
            case CASH -> new PaymentRequest(PaymentMethod.CASH, Money.parse(form.tendered(), text("checkout.cashTendered")),
                    null, null, null, List.of());
            case CARD -> PaymentRequest.card(form.cardReference().trim(), form.cardBank().trim());
            case TRANSFER -> PaymentRequest.transfer(form.transferReference().trim(), form.transferBank().trim());
            case SPLIT -> {
                List<PaymentPart> parts = List.of(
                        PaymentPart.cash(Money.parse(form.cashPart(), text("checkout.cashAmount")), null, null),
                        PaymentPart.card(Money.parse(form.cardPart(), text("checkout.cardAmount")),
                                form.cardPartReference(), form.cardPartBank()),
                        PaymentPart.transfer(Money.parse(form.transferPart(), text("checkout.transferAmount")),
                                form.transferPartReference(), form.transferPartBank()));
                CheckoutCalculator.validatePaymentParts(parts, total, true);
                yield PaymentRequest.split(parts);
            }
        };
    }

    private void loadCommittedReceipt(SaleResult result) {
        runTask(new Task<ReceiptData>() {
            @Override protected ReceiptData call() throws Exception { return receipts.receiptFor(result.saleId()); }
        }, receipt -> {
            showReceipt(receipt);
            printReceipt(receipt);
        }, error -> {
            LOGGER.log(Level.WARNING, "Sale committed, but its receipt snapshot could not be loaded.", error);
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle(text("checkout.receipt"));
            alert.setHeaderText(text("checkout.saleCommitted"));
            alert.setContentText(text("checkout.receiptUnavailable") + "\n" + result.invoiceNumber());
            alert.showAndWait();
        });
    }

    private void reloadCustomersAfterSale() {
        setBusy(true);
        runTask(new Task<List<CustomerChoice>>() {
            @Override protected List<CustomerChoice> call() throws Exception {
                List<CustomerChoice> loaded = customers.list();
                if (loaded.stream().noneMatch(choice -> "walk-in customer".equalsIgnoreCase(choice.name().trim())))
                    throw new IllegalStateException("Walk-in Customer is missing.");
                return loaded;
            }
        }, refreshed -> {
            customerChoices = refreshed;
            walkIn = customerChoices.stream().filter(choice -> "walk-in customer".equalsIgnoreCase(choice.name().trim()))
                    .findFirst().orElseThrow(() -> new IllegalStateException("Walk-in Customer is missing."));
            selectChoice(walkIn);
            setBusy(false);
        }, error -> {
            LOGGER.log(Level.WARNING, "Sale was committed, but customer balances could not be refreshed.", error);
            setBusy(false);
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle(text("checkout.saleCommitted"));
            alert.setHeaderText(text("checkout.saleCommitted"));
            alert.setContentText(text("checkout.customerRefreshFailed"));
            alert.showAndWait();
        });
    }

    private void showReceipt(ReceiptData receipt) {
        TextArea content = new TextArea(receiptText(receipt));
        content.setEditable(false);
        content.setWrapText(false);
        content.getStyleClass().add("receipt-preview");
        content.setPrefColumnCount(42);
        content.setPrefRowCount(Math.max(20, receipt.items().size() * 2 + 12));
        Button print = new Button(text("checkout.print"));
        print.getStyleClass().add("primary-button");
        Button close = new Button(text("checkout.close"));
        VBox box = new VBox(10, content, new javafx.scene.layout.HBox(8, print, close));
        box.setPadding(new Insets(14));
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(text("checkout.receipt"));
        dialog.getDialogPane().setContent(box);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        Node closeButton = dialog.getDialogPane().lookupButton(ButtonType.CLOSE);
        closeButton.setVisible(false);
        close.setOnAction(event -> dialog.close());
        print.setOnAction(event -> printReceipt(receipt));
        dialog.initOwner(paymentDetails.getScene().getWindow());
        dialog.show();
    }

    private void printReceipt(ReceiptData receipt) {
        runTask(new Task<Void>() {
            @Override protected Void call() throws Exception {
                com.mycompany.easymartpos.ui.ReceiptDialog.printSilentlyEnglish(receipt);
                return null;
            }
        }, ignored -> setStatus(text("checkout.printSubmitted"), false), error -> {
            LOGGER.log(Level.WARNING, "Sale was saved, but its receipt could not be printed.", error);
            Alert alert = new Alert(Alert.AlertType.WARNING);
            alert.setTitle(text("checkout.receipt"));
            alert.setHeaderText(text("checkout.saleCommitted"));
            alert.setContentText(text("checkout.printFailed") + "\n" + text("checkout.reprintFromHistory"));
            alert.showAndWait();
        });
    }

    private String receiptText(ReceiptData receipt) {
        StringBuilder text = new StringBuilder();
        text.append(FxMessages.text("brand.store")).append('\n')
                .append(FxMessages.text("checkout.invoice")).append(": ").append(receipt.invoiceNumber()).append('\n')
                .append(FxMessages.text("checkout.date")).append(": ").append(receipt.saleDateTime()).append('\n')
                .append(FxMessages.text("checkout.cashier")).append(": ").append(receipt.cashier()).append('\n')
                .append(FxMessages.text("checkout.customer")).append(": ").append(receipt.customerName()).append('\n')
                .append("------------------------------------------\n");
        for (ReceiptData.ReceiptItem item : receipt.items()) {
            text.append(item.productName()).append('\n')
                    .append(quantityText(item.quantity())).append(" x ").append(money(item.finalUnitPrice()))
                    .append(" = ").append(money(item.itemTotal())).append('\n');
        }
        text.append("------------------------------------------\n")
                .append(FxMessages.text("checkout.subtotal")).append(": ").append(money(receipt.subtotal())).append('\n')
                .append(FxMessages.text("checkout.receiptDiscount")).append(": ").append(money(receipt.discount())).append('\n')
                .append(FxMessages.text("checkout.grandTotal")).append(": ").append(money(receipt.grandTotal())).append('\n');
        for (ReceiptData.ReceiptPayment payment : receipt.payments()) {
            text.append(FxMessages.text("checkout.payment")).append(" (").append(payment.method()).append("): ")
                    .append(money(payment.amount())).append('\n');
            if (payment.changeAmount() != null && payment.changeAmount().signum() > 0)
                text.append(FxMessages.text("checkout.change")).append(": ").append(money(payment.changeAmount())).append('\n');
        }
        text.append("------------------------------------------\n").append(FxMessages.text("checkout.thankYou")).append('\n');
        return text.toString();
    }

    private void refreshCart() {
        cartTable.getItems().setAll(cart);
        updateTotals();
        refreshLoyalty();
        if (cart.isEmpty()) {
            setBusy(false);
            return;
        }
        setBusy(true);
        CustomerChoice customer = selectedCustomer();
        List<CartItem> snapshot = new ArrayList<>(cart);
        runTask(new Task<Void>() {
            @Override protected Void call() throws Exception {
                promotions.applyEligiblePromotions(snapshot, customer, LocalDateTime.now());
                return null;
            }
        }, ignored -> {
            cartTable.refresh();
            validateRedemptionAfterRecalculation();
            updateTotals();
            setBusy(false);
            if (focusBarcodeAfterRefresh) {
                focusBarcodeAfterRefresh = false;
                barcode.requestFocus();
            }
        }, this::finishBusyError);
    }

    private void updateTotals() {
        BigDecimal saleSubtotal = CheckoutCalculator.subtotal(cart);
        BigDecimal discountAmount = Money.zero();
        try {
            if (Authorization.isAllowed(Authorization.Permission.ADMINISTRATION))
                discountAmount = CheckoutCalculator.discountAmount(discount.getText(), saleSubtotal);
        } catch (IllegalArgumentException ignored) {
            discountAmount = Money.zero();
        }
        BigDecimal payable = saleSubtotal.subtract(discountAmount).max(Money.zero());
        subtotal.setText(text("checkout.subtotal") + ": " + money(saleSubtotal));
        savings.setText(text("checkout.savings") + ": "
                + money(CheckoutCalculator.customerSaving(cart).add(cart.stream().map(CartItem::promotionSaving)
                        .reduce(Money.zero(), BigDecimal::add))));
        grandTotal.setText(money(payable.subtract(BigDecimal.valueOf(appliedRedemptionPoints)).max(Money.zero())));
        updateChange();
    }

    private BigDecimal totalAfterDiscount() {
        BigDecimal amount = Authorization.isAllowed(Authorization.Permission.ADMINISTRATION)
                ? CheckoutCalculator.discountAmount(discount.getText(), CheckoutCalculator.subtotal(cart)) : Money.zero();
        return CheckoutCalculator.total(CheckoutCalculator.subtotal(cart), amount);
    }

    private BigDecimal totalAfterRedemption() {
        return totalAfterDiscount().subtract(BigDecimal.valueOf(appliedRedemptionPoints)).max(Money.zero());
    }

    private void refreshLoyalty() {
        CustomerChoice customer = selectedCustomer();
        boolean visible = customer != null && customer.loyaltyCustomer();
        loyaltySection.setVisible(visible);
        loyaltySection.setManaged(visible);
        pointsBalance.setText(visible ? Integer.toString(customer.loyaltyPoints()) : "0");
        boolean redeemable = visible && customer.loyaltyPoints() >= 100;
        redeemPoints.setDisable(!redeemable);
        redeemButton.setDisable(!redeemable);
        if (!redeemable && appliedRedemptionPoints > 0) {
            appliedRedemptionPoints = 0;
            redeemPoints.clear();
            redemption.setText("");
        }
    }

    private void selectChoice(CustomerChoice choice) {
        if (choice == null) return;
        selectingCustomer = true;
        customerChoice.getItems().setAll(customerChoices);
        customerChoice.getSelectionModel().select(choice);
        customerSearch.setText(choice.name());
        selectingCustomer = false;
        refreshLoyalty();
    }

    private CustomerChoice selectedCustomer() {
        CustomerChoice selected = customerChoice.getValue();
        if (selected != null) return selected;
        String input = customerSearch.getText().trim();
        if (input.isEmpty()) return walkIn;
        return customerChoices.stream().filter(choice -> choice.name().equalsIgnoreCase(input)
                || choice.isExactPhoneLookup(input)).findFirst().orElse(null);
    }

    private void filterCustomers(String query) {
        if (selectingCustomer || customerChoice == null) return;
        String normalized = query == null ? "" : query.trim();
        List<CustomerChoice> matching = customerChoices.stream().filter(choice -> choice.matchesLookup(normalized)).toList();
        customerChoice.getItems().setAll(matching);
        if (normalized.isEmpty() && walkIn != null) customerChoice.getItems().setAll(customerChoices);
        if (!normalized.isEmpty() && !matching.isEmpty()) customerChoice.show();
    }

    private void chooseProduct(Product product) {
        selectedProduct = product;
        productChoice.getEditor().setText(product.name());
        productChoice.getSelectionModel().select(product);
        quantity.requestFocus();
        quantity.selectAll();
    }

    private BatchResolution effectiveResolution(int productId, BigDecimal requested, BigDecimal price,
            CartItem excluded) throws Exception {
        BatchResolution resolution = batches.resolveForPrice(productId, requested, price);
        List<BatchStock> available = effectiveBatches(resolution.sellableBatches(), reservedByBatch(excluded));
        BigDecimal total = available.stream().map(BatchStock::quantityAvailable).reduce(BigDecimal.ZERO, BigDecimal::add);
        List<BatchAllocation> allocations = new ArrayList<>();
        BigDecimal remaining = requested;
        for (BatchStock batch : available) {
            if (batch.sellingPrice().compareTo(price) != 0 || remaining.signum() <= 0) continue;
            BigDecimal assigned = remaining.min(batch.quantityAvailable());
            if (assigned.signum() > 0) {
                allocations.add(new BatchAllocation(batch.batchId(), assigned, batch.costPrice(), batch.sellingPrice(),
                        batch.retailPrice(), batch.expiryDate()));
                remaining = remaining.subtract(assigned);
            }
        }
        return new BatchResolution(total.compareTo(requested) >= 0 ? BatchResolutionStatus.SINGLE_PRICE_AUTO : BatchResolutionStatus.NO_STOCK,
                requested, total, allocations, available);
    }

    private Map<Integer, BigDecimal> reservedByBatch(CartItem excluded) {
        Map<Integer, BigDecimal> reserved = new LinkedHashMap<>();
        for (CartItem item : cart) {
            if (item == excluded) continue;
            for (BatchAllocation allocation : item.batchAllocations())
                reserved.merge(allocation.batchId(), allocation.quantity(), BigDecimal::add);
        }
        return reserved;
    }

    private List<BatchStock> effectiveBatches(List<BatchStock> stock, Map<Integer, BigDecimal> reserved) {
        return stock.stream().map(batch -> {
            BigDecimal remaining = batch.quantityAvailable().subtract(reserved.getOrDefault(batch.batchId(), BigDecimal.ZERO))
                    .max(BigDecimal.ZERO);
            return new BatchStock(batch.batchId(), batch.productId(), batch.costPrice(), batch.sellingPrice(),
                    batch.retailPrice(), batch.expiryDate(), remaining);
        }).toList();
    }

    private List<PriceOption> priceOptions(List<BatchStock> stock) {
        Map<BigDecimal, PriceOption> options = new LinkedHashMap<>();
        for (BatchStock batch : stock) {
            BigDecimal key = batch.sellingPrice().stripTrailingZeros();
            PriceOption option = options.get(key);
            if (option == null) options.put(key, new PriceOption(batch.sellingPrice(), batch.retailPrice(),
                    batch.expiryDate(), batch.quantityAvailable()));
            else options.put(key, new PriceOption(option.sellingPrice(), option.retailPrice(),
                    earlier(option.expiry(), batch.expiryDate()), option.available().add(batch.quantityAvailable())));
        }
        return options.values().stream().filter(option -> option.available().signum() > 0).toList();
    }

    private Optional<PriceOption> choosePrice(List<PriceOption> options) {
        ChoiceDialog<PriceOption> dialog = new ChoiceDialog<>(options.get(0), options);
        dialog.setTitle(text("checkout.stockPrice"));
        dialog.setHeaderText(text("checkout.choosePhysicalPrice"));
        dialog.setContentText(text("checkout.availableQuantity"));
        return dialog.showAndWait();
    }

    private CartItem lineForPrice(int productId, BigDecimal price) {
        return cart.stream().filter(item -> item.productId() == productId && item.ourPrice().compareTo(price) == 0)
                .findFirst().orElse(null);
    }

    private IllegalArgumentException insufficient(BatchResolution resolution) {
        return new IllegalArgumentException(text("checkout.insufficientStock") + "\n" + text("checkout.requested")
                + ": " + quantityText(resolution.requestedQuantity()) + "\n" + text("checkout.available")
                + ": " + quantityText(resolution.availableQuantity()));
    }

    private void installShortcuts() {
        Scene scene = paymentDetails.getScene();
        if (scene == null) return;
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F1), () -> barcode.requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F2), () -> tendered.requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F3), () -> cartTable.requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F4), () -> customerSearch.requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F5), this::chooseCash);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F6), this::chooseCard);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F7), this::chooseTransfer);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F8), this::chooseSplit);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F9), this::holdSale);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F10), this::recallSale);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F11), this::checkPrice);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F12), this::completeSale);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.F, KeyCombination.CONTROL_DOWN), () -> productChoice.getEditor().requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.L, KeyCombination.CONTROL_DOWN), () -> customerSearch.requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.N, KeyCombination.CONTROL_DOWN), this::newSale);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.ESCAPE), () -> barcode.requestFocus());
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.DELETE), this::removeSelected);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.ADD), this::increaseQuantity);
        scene.getAccelerators().put(new KeyCodeCombination(KeyCode.SUBTRACT), this::decreaseQuantity);
    }

    private void newSale() {
        if (busy) return;
        cart.clear();
        discount.clear();
        appliedRedemptionPoints = 0;
        redeemPoints.clear();
        tendered.clear();
        selectChoice(walkIn);
        refreshCart();
        barcode.requestFocus();
    }

    private void resetPaymentFields() {
        tendered.clear();
        cardReference.clear();
        cardBank.clear();
        transferReference.clear();
        transferBank.clear();
        cashPart.setText("0.00");
        cardPart.setText("0.00");
        cardPartReference.clear();
        cardPartBank.clear();
        transferPart.setText("0.00");
        transferPartReference.clear();
        transferPartBank.clear();
        setPaymentMethod(PaymentMethod.CASH);
    }

    private void checkPrice() {
        if (busy) return;
        Product product = selectedProduct;
        if (product == null) {
            setStatus(text("checkout.selectProduct"), true);
            return;
        }
        setBusy(true);
        runTask(new Task<BatchResolution>() {
            @Override protected BatchResolution call() throws Exception { return batches.resolve(product.id(), BigDecimal.ONE); }
        }, resolution -> {
            List<PriceOption> options = priceOptions(effectiveBatches(resolution.sellableBatches(), reservedByBatch(null)));
            if (options.isEmpty()) setStatus(text("checkout.noStock"), true);
            else {
                Alert alert = new Alert(Alert.AlertType.INFORMATION);
                alert.setTitle(text("checkout.priceCheck"));
                alert.setHeaderText(product.name());
                alert.setContentText(options.stream().map(PriceOption::toString).collect(java.util.stream.Collectors.joining("\n")));
                alert.showAndWait();
            }
            setBusy(false);
        }, this::finishBusyError);
    }

    private void validateRedemptionAfterRecalculation() {
        if (appliedRedemptionPoints == 0) return;
        CustomerChoice customer = selectedCustomer();
        try {
            if (customer == null || !customer.loyaltyCustomer()
                    || LoyaltyPointCalculator.redeemedPoints(customer.loyaltyPoints(), totalAfterDiscount(),
                            appliedRedemptionPoints) != appliedRedemptionPoints) {
                clearRedemption();
            }
        } catch (IllegalArgumentException exception) {
            clearRedemption();
        }
    }

    private void clearRedemption() {
        appliedRedemptionPoints = 0;
        redeemPoints.clear();
        redemption.setText("");
        setStatus(text("checkout.redemptionCleared"), true);
    }

    private void render() {
        title.setText(text("checkout.title"));
        productLabel.setText(text("checkout.product"));
        quantityLabel.setText(text("checkout.quantity"));
        barcodeLabel.setText(text("checkout.barcode"));
        customerLabel.setText(text("checkout.customer"));
        selectedCustomerLabel.setText(text("checkout.selectedCustomer"));
        cartTitle.setText(text("checkout.cart"));
        cartHint.setText(text("checkout.cartHint"));
        discountLabel.setText(text("checkout.discount"));
        paymentTitle.setText(text("checkout.payment"));
        totalLabel.setText(text("checkout.grandTotal"));
        pointsLabel.setText(text("checkout.points"));
        dashboardButton.setText(text("checkout.dashboard"));
        addButton.setText(text("checkout.add"));
        removeButton.setText(text("checkout.remove"));
        applyDiscountButton.setText(text("checkout.applyDiscount"));
        cashMode.setText(text("checkout.cash"));
        cardMode.setText(text("checkout.card"));
        transferMode.setText(text("checkout.transfer"));
        splitMode.setText(text("checkout.split"));
        redeemButton.setText(text("checkout.redeem"));
        exactButton.setText(text("checkout.exact"));
        holdButton.setText(text("checkout.hold"));
        recallButton.setText(text("checkout.recall"));
        completeButton.setText(text("checkout.complete"));
        productChoice.setPromptText(text("checkout.productSearch"));
        customerSearch.setPromptText(text("checkout.customerSearch"));
        barcode.setPromptText(text("checkout.barcodePrompt"));
        discount.setPromptText(text("checkout.discountPrompt"));
        redeemPoints.setPromptText(text("checkout.redeemPoints"));
        tendered.setPromptText(text("checkout.cashTendered"));
        cardReference.setPromptText(text("checkout.cardReference"));
        cardBank.setPromptText(text("checkout.cardBank"));
        transferReference.setPromptText(text("checkout.transferReference"));
        transferBank.setPromptText(text("checkout.transferBank"));
        cashPart.setPromptText(text("checkout.cashAmount"));
        cardPart.setPromptText(text("checkout.cardAmount"));
        cardPartReference.setPromptText(text("checkout.cardReference"));
        cardPartBank.setPromptText(text("checkout.cardBank"));
        transferPart.setPromptText(text("checkout.transferAmount"));
        transferPartReference.setPromptText(text("checkout.transferReference"));
        transferPartBank.setPromptText(text("checkout.transferBank"));
        splitHint.setText(text("checkout.splitHint"));
        invoiceLabel.setText(text("checkout.invoicePending"));
        paymentDetailsTitle.setText(text(switch (paymentMethod) {
            case CASH -> "checkout.cashTendered";
            case CARD -> "checkout.cardReference";
            case TRANSFER -> "checkout.transferReference";
            case SPLIT -> "checkout.splitHint";
        }));
        nameColumn.setText(text("checkout.colProduct"));
        quantityColumn.setText(text("checkout.colQuantity"));
        priceColumn.setText(text("checkout.colPrice"));
        promotionColumn.setText(text("checkout.colPromotion"));
        totalColumn.setText(text("checkout.colTotal"));
        updateTotals();
    }

    private void setBusy(boolean value) {
        busy = value;
        dashboardButton.setDisable(value);
        productChoice.setDisable(value);
        customerChoice.setDisable(value);
        customerSearch.setDisable(value);
        barcode.setDisable(value);
        quantity.setDisable(value);
        discount.setDisable(value || !Authorization.isAllowed(Authorization.Permission.ADMINISTRATION));
        applyDiscountButton.setDisable(value || !Authorization.isAllowed(Authorization.Permission.ADMINISTRATION));
        paymentDetails.setDisable(value);
        cashMode.setDisable(value);
        cardMode.setDisable(value);
        transferMode.setDisable(value);
        splitMode.setDisable(value);
        redeemPoints.setDisable(value || selectedCustomer() == null || !selectedCustomer().loyaltyCustomer()
                || selectedCustomer().loyaltyPoints() < 100);
        redeemButton.setDisable(value || redeemPoints.isDisabled());
        addButton.setDisable(value);
        completeButton.setDisable(value);
        holdButton.setDisable(value);
        recallButton.setDisable(value);
        removeButton.setDisable(value);
        increaseButton.setDisable(value);
        decreaseButton.setDisable(value);
    }

    private <T> void runTask(Task<T> task, java.util.function.Consumer<T> success,
            java.util.function.Consumer<Throwable> failure) {
        task.setOnSucceeded(event -> {
            try {
                success.accept(task.getValue());
            } catch (RuntimeException exception) {
                failure.accept(exception);
            }
        });
        task.setOnFailed(event -> failure.accept(task.getException()));
        Thread worker = new Thread(task, "javafx-checkout-task");
        worker.setDaemon(true);
        worker.start();
    }

    private void finishBusyError(Throwable error) {
        LOGGER.log(Level.WARNING, "Checkout operation failed.", error);
        setBusy(false);
        setStatus(message(error), true);
    }

    private void setStatus(String message, boolean error) {
        status.setText(message == null ? text("checkout.operationFailed") : message);
        status.getStyleClass().removeAll("status-error", "status-success");
        status.getStyleClass().add(error ? "status-error" : "status-success");
    }

    private String message(Throwable error) {
        Throwable cause = error;
        while (cause.getCause() != null && (cause.getMessage() == null || cause.getMessage().isBlank())) cause = cause.getCause();
        return cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
    }

    private String text(String key) { return FxMessages.text(key); }
    private static String money(BigDecimal value) { return "LKR " + (value == null ? "0.00" : value.setScale(2, RoundingMode.HALF_UP).toPlainString()); }
    private static String quantityText(BigDecimal value) { return value.stripTrailingZeros().toPlainString(); }
    private static java.time.LocalDate earlier(java.time.LocalDate left, java.time.LocalDate right) {
        if (left == null) return right;
        if (right == null) return left;
        return left.isBefore(right) ? left : right;
    }
    private static void setVisible(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static String textForPrice(PriceOption option) {
        return money(option.sellingPrice()) + " | " + (option.retailPrice() == null ? "-" : money(option.retailPrice()))
                + " | " + (option.expiry() == null ? "-" : option.expiry())
                + " | " + quantityText(option.available());
    }

    private record InitialData(List<CustomerChoice> customers) { }
    private record PaymentForm(PaymentMethod method, String tendered, String cardReference, String cardBank,
            String transferReference, String transferBank, String cashPart, String cardPart,
            String cardPartReference, String cardPartBank, String transferPart,
            String transferPartReference, String transferPartBank, String discount) { }
    private record PriceOption(BigDecimal sellingPrice, BigDecimal retailPrice, java.time.LocalDate expiry, BigDecimal available) {
        @Override public String toString() { return textForPrice(this); }
    }
    private record HeldLine(int productId, BigDecimal quantity, BigDecimal price, BigDecimal retailPrice,
            List<BatchAllocation> allocations) {
        private HeldLine { allocations = List.copyOf(allocations); }
    }
    private record HeldSale(int customerId, String discount, List<HeldLine> lines, LocalDateTime heldAt) {
        private HeldSale { lines = List.copyOf(lines); }
        @Override public String toString() { return heldAt.toString() + " — " + lines.size() + " " + FxMessages.text("checkout.items"); }
    }
}
