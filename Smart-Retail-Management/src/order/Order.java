package order;

import product.MenuItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class Order {

    private final String orderId;
    private final String orderNumber;

    private String pickupName;
    private String customerId;

    private final String cashierId;

    private String tableSessionId;

    private final OrderType type;

    private OrderStatus status;

    private final LocalDateTime createdAt;

    private LocalDateTime paidAt;
    private LocalDateTime completedAt;

    private final List<OrderItem> items;

    private BigDecimal discountAmount;
    private BigDecimal taxAmount;

    private final BigDecimal taxRatePercent;

    private String customerNotes;
    private String discountPolicyId;
    private String discountApproverId;

    private BigDecimal approvedDiscount;

    private int redeemedPoints;

    public Order(String orderId,
                 String orderNumber,
                 String pickupName,
                 String cashierId,
                 OrderType type,
                 BigDecimal taxRatePercent) {

        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid order ID");
        }

        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid order number");
        }

        if (pickupName == null || pickupName.isBlank()) {
            throw new IllegalArgumentException(
                    "Pickup name is required");
        }

        if (cashierId == null || cashierId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid cashier ID");
        }

        if (type == null) {
            throw new IllegalArgumentException(
                    "Order type is required");
        }

        if (taxRatePercent == null ||
                taxRatePercent.signum() < 0) {

            throw new IllegalArgumentException(
                    "Invalid tax rate");
        }

        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.pickupName = pickupName;
        this.cashierId = cashierId;
        this.type = type;
        this.taxRatePercent = taxRatePercent;

        this.createdAt = LocalDateTime.now();
        this.status = OrderStatus.DRAFT;

        this.items = new ArrayList<>();

        this.taxAmount = BigDecimal.ZERO;
        this.customerNotes = "";

        invalidateDiscount();
    }

    private void requireDraft() {

        if (status != OrderStatus.DRAFT) {

            throw new IllegalStateException(
                    "Only draft orders can be modified");
        }
    }

    public void addItem(OrderItem item) {

        requireDraft();

        if (item == null ||
                !item.getProduct().isSellable()) {

            throw new IllegalArgumentException(
                    "Invalid or unavailable order item");
        }

        for (OrderItem existing : items) {

            if (existing.getLineId().equals(
                    item.getLineId())) {

                throw new IllegalArgumentException(
                        "Duplicate order line ID");
            }
        }

        items.add(new OrderItem(item));

        invalidateDiscount();
    }

    public void removeItem(String lineId) {

        requireDraft();

        OrderItem item = findItem(lineId);

        items.remove(item);

        invalidateDiscount();
    }

    public void updateQuantity(
            String lineId,
            BigDecimal quantity) {

        requireDraft();

        OrderItem item = findItem(lineId);

        item.setQuantity(quantity);

        invalidateDiscount();
    }

    public void replaceItem(OrderItem replacement) {

        requireDraft();

        if (replacement == null ||
                !replacement.getProduct().isSellable()) {

            throw new IllegalArgumentException(
                    "Invalid replacement item");
        }

        OrderItem existing = findItem(
                replacement.getLineId());

        int index = items.indexOf(existing);

        items.set(index, new OrderItem(replacement));

        invalidateDiscount();
    }

    private OrderItem findItem(String lineId) {

        if (lineId == null || lineId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid line ID");
        }

        for (OrderItem item : items) {

            if (item.getLineId().equals(lineId)) {

                return item;
            }
        }

        throw new IllegalArgumentException(
                "Order item not found");
    }

    public void setCustomerName(String name) {

        requireDraft();

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Customer name is required");
        }

        this.pickupName = name;

        invalidateDiscount();
    }

    public void setCustomerId(String customerId) {

        requireDraft();

        this.customerId =
                customerId == null || customerId.isBlank()
                        ? null : customerId;

        invalidateDiscount();
    }

    public void setTableSessionId(String tableSessionId) {

        requireDraft();

        if (tableSessionId != null &&
                !tableSessionId.isBlank() &&
                type != OrderType.DINE_IN) {

            throw new IllegalArgumentException(
                    "Only dine-in orders use table sessions");
        }

        this.tableSessionId =
                tableSessionId == null ||
                        tableSessionId.isBlank()
                        ? null : tableSessionId;
    }

    public void setCustomerNotes(String notes) {

        requireDraft();

        this.customerNotes =
                notes == null ? "" : notes;
    }

    public BigDecimal calculateSubtotal() {

        BigDecimal subtotal = BigDecimal.ZERO;

        for (OrderItem item : items) {

            subtotal = subtotal.add(
                    item.calculateSubtotal());
        }

        return subtotal;
    }

    public void recordValidatedDiscount(
            String policyId,
            String approverId,
            BigDecimal amount,
            int redeemedPoints) {

        requireDraft();

        if (policyId == null || policyId.isBlank()) {

            throw new IllegalArgumentException(
                    "Discount policy ID is required");
        }

        if (amount == null ||
                amount.signum() < 0 ||
                amount.compareTo(calculateSubtotal()) > 0) {

            throw new IllegalArgumentException(
                    "Invalid discount amount");
        }

        if (redeemedPoints < 0) {

            throw new IllegalArgumentException(
                    "Invalid redeemed points");
        }

        this.discountPolicyId = policyId;

        this.discountApproverId =
                approverId == null || approverId.isBlank()
                        ? null : approverId;

        this.discountAmount = amount;

        this.approvedDiscount =
                this.discountApproverId == null
                        ? BigDecimal.ZERO : amount;

        this.redeemedPoints = redeemedPoints;
    }

    public void removeDiscount() {

        requireDraft();

        invalidateDiscount();
    }

    private void invalidateDiscount() {

        this.discountAmount = BigDecimal.ZERO;
        this.approvedDiscount = BigDecimal.ZERO;

        this.discountPolicyId = null;
        this.discountApproverId = null;

        this.redeemedPoints = 0;
    }

    public BigDecimal calculateDiscount() {

        return discountAmount.min(calculateSubtotal());
    }

    public BigDecimal calculateTax() {

        if (paidAt != null) {

            return taxAmount;
        }

        return calculateSubtotal()
                .subtract(calculateDiscount())
                .multiply(taxRatePercent)
                .divide(
                        new BigDecimal("100"),
                        2,
                        RoundingMode.HALF_UP
                );
    }

    public BigDecimal calculateTotal() {

        return calculateSubtotal()
                .subtract(calculateDiscount())
                .add(calculateTax())
                .setScale(2, RoundingMode.HALF_UP);
    }

    public boolean requiresPreparation() {

        for (OrderItem item : items) {

            if (item.getProduct() instanceof MenuItem) {

                return true;
            }
        }

        return false;
    }

    public void changeStatus(OrderStatus newStatus) {

        if (newStatus == null) {

            throw new IllegalArgumentException(
                    "Order status is required");
        }

        switch (status) {

            case DRAFT:

                if (newStatus == OrderStatus.CANCELLED) {

                    cancel();
                    return;
                }

                if (newStatus == OrderStatus.PAID) {

                    validateForPayment();

                    this.taxAmount = calculateTax();
                    this.paidAt = LocalDateTime.now();
                    this.status = OrderStatus.PAID;

                    return;
                }

                break;

            case PAID:

                if (requiresPreparation() &&
                        newStatus == OrderStatus.PREPARING) {

                    this.status = newStatus;
                    return;
                }

                if (!requiresPreparation() &&
                        newStatus == OrderStatus.COMPLETED) {

                    completeOrder();
                    return;
                }

                break;

            case PREPARING:

                if (newStatus == OrderStatus.READY) {

                    this.status = newStatus;
                    return;
                }

                break;

            case READY:

                if (newStatus == OrderStatus.COMPLETED) {

                    completeOrder();
                    return;
                }

                break;

            case COMPLETED:
            case CANCELLED:

                break;
        }

        throw new IllegalStateException(
                "Invalid order status transition");
    }

    private void validateForPayment() {

        if (items.isEmpty()) {

            throw new IllegalStateException(
                    "Order must contain at least one item");
        }

        if (type == OrderType.DINE_IN &&
                tableSessionId == null) {

            throw new IllegalStateException(
                    "Dine-in order requires a table session");
        }

        for (OrderItem item : items) {

            if (item.calculateCurrentUnitPrice()
                    .compareTo(item.getPriceSnapshot()) != 0) {

                throw new IllegalStateException(
                        "Product price has changed");
            }

            item.getRecipeRequirements();
        }
    }

    private void completeOrder() {

        this.completedAt = LocalDateTime.now();
        this.status = OrderStatus.COMPLETED;
    }

    public void cancel() {

        requireDraft();

        this.status = OrderStatus.CANCELLED;
    }

    public List<OrderItem> getItems() {

        List<OrderItem> copies = new ArrayList<>();

        for (OrderItem item : items) {

            copies.add(new OrderItem(item));
        }

        return List.copyOf(copies);
    }

    public String getOrderId() {
        return orderId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public String getPickupName() {
        return pickupName;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getCashierId() {
        return cashierId;
    }

    public String getTableSessionId() {
        return tableSessionId;
    }

    public OrderType getType() {
        return type;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public BigDecimal getDiscountAmount() {
        return calculateDiscount();
    }

    public BigDecimal getTaxAmount() {
        return calculateTax();
    }

    public BigDecimal getTaxRatePercent() {
        return taxRatePercent;
    }

    public String getCustomerNotes() {
        return customerNotes;
    }

    public String getDiscountPolicyId() {
        return discountPolicyId;
    }

    public String getDiscountApproverId() {
        return discountApproverId;
    }

    public BigDecimal getApprovedDiscount() {
        return approvedDiscount;
    }

    public int getRedeemedPoints() {
        return redeemedPoints;
    }
}