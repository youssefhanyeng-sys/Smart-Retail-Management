package order;

import product.MenuItem;
import product.Product;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

public class Order {

    private final int orderId;
    private final int orderNumber;

    private String pickupName;
    private int customerId; // 0 means guest / no registered customer

    private final int cashierId;

    private int tableSessionId; // 0 means no table session

    private final OrderType type;

    private OrderStatus status;

    private final LocalDateTime createdAt;

    private LocalDateTime paidAt;
    private LocalDateTime completedAt;

    private final List<OrderItem> items;

    // Any draft edit or discount write invalidates an earlier authorization.
    private long discountRevision;

    public long getDiscountRevision() {
        return discountRevision;
    }

    private BigDecimal discountAmount;
    private BigDecimal taxAmount;

    private final BigDecimal taxRatePercent;

    private String customerNotes;
    private int discountPolicyId;
    private int discountApproverId;

    private BigDecimal approvedDiscount;

    private int redeemedPoints;

    /** Preserve historical state without invoking checkout or sampling the clock. */
    public Order(Order source, Map<String, Product> copiedProducts) {
        orderId = source.orderId;
        orderNumber = source.orderNumber;
        pickupName = source.pickupName;
        customerId = source.customerId;
        cashierId = source.cashierId;
        tableSessionId = source.tableSessionId;
        type = source.type;
        status = source.status;
        createdAt = source.createdAt;
        paidAt = source.paidAt;
        completedAt = source.completedAt;
        discountRevision = source.discountRevision;
        discountAmount = source.discountAmount;
        taxAmount = source.taxAmount;
        taxRatePercent = source.taxRatePercent;
        customerNotes = source.customerNotes;
        discountPolicyId = source.discountPolicyId;
        discountApproverId = source.discountApproverId;
        approvedDiscount = source.approvedDiscount;
        redeemedPoints = source.redeemedPoints;
        items = new ArrayList<>(source.items.size());
        for (OrderItem item : source.items) {
            String id = item.getProduct().getProductId();
            Product copy = copiedProducts.get(id);
            if (copy == null) throw new IllegalStateException("Missing product " + id + " in order " + orderId);
            items.add(new OrderItem(item, copy));
        }
    }

    public Order(int orderId,
                 int orderNumber,
                 String pickupName,
                 int cashierId,
                 OrderType type,
                 BigDecimal taxRatePercent) {
        this(orderId, orderNumber, pickupName, cashierId, type, taxRatePercent, LocalDateTime.now());
    }

    private Order(int orderId, int orderNumber, String pickupName, int cashierId, OrderType type,
                  BigDecimal taxRatePercent, LocalDateTime createdAt) {

        if (orderId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid order ID");
        }

        if (orderNumber <= 0) {
            throw new IllegalArgumentException(
                    "Invalid order number");
        }

        if (pickupName == null || pickupName.isBlank()) {
            throw new IllegalArgumentException(
                    "Pickup name is required");
        }

        if (cashierId <= 0) {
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

        this.createdAt = java.util.Objects.requireNonNull(createdAt);
        this.status = OrderStatus.DRAFT;

        this.items = new ArrayList<>();

        this.taxAmount = BigDecimal.ZERO;
        this.customerNotes = "";

        invalidateDiscount();
    }

    /** Restore recorded facts without rechecking today's prices or running checkout. */
    public static Order restore(int id, int number, String name, int cashier, OrderType type, BigDecimal rate,
                                LocalDateTime created, int customer, int session, String notes,
                                List<OrderItem> lines, int policy, int approver, BigDecimal discount,
                                int points, BigDecimal tax, OrderStatus status, LocalDateTime paid,
                                LocalDateTime completed) {
        Order order = new Order(id, number, name, cashier, type, rate, created);
        order.setCustomerId(customer);
        order.setTableSessionId(session);
        order.setCustomerNotes(notes);
        HashSet<Integer> seen = new java.util.HashSet<Integer>();
        for (OrderItem line : lines) {
            if (!seen.add(line.getLineId())) throw new IllegalArgumentException("Duplicate order line");
            order.items.add(new OrderItem(line));
        }
        if (policy != 0) order.recordValidatedDiscount(policy, approver, discount, points);
        else if (approver != 0 || discount.signum() != 0 || points != 0) {
            throw new IllegalArgumentException("Missing discount policy");
        }
        boolean requiresPayment = status != OrderStatus.DRAFT && status != OrderStatus.CANCELLED;
        if (status == null || (paid != null) != requiresPayment
                || (completed != null) != (status == OrderStatus.COMPLETED)
                || (paid != null && (paid.isBefore(created) || lines.isEmpty()
                    || (type == OrderType.DINE_IN && session == 0)))
                || (completed != null && completed.isBefore(paid))
                || ((status == OrderStatus.PREPARING || status == OrderStatus.READY) && !order.requiresPreparation())
                || order.calculateTax().compareTo(tax) != 0) {
            throw new IllegalArgumentException("Invalid history for order " + id);
        }
        order.status = status;
        order.paidAt = paid;
        order.completedAt = completed;
        order.taxAmount = tax;
        return order;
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

            if (existing.getLineId() == item.getLineId()) {

                throw new IllegalArgumentException(
                        "Duplicate order line ID");
            }
        }

        items.add(new OrderItem(item));

        invalidateDiscount();
    }

    public void removeItem(int lineId) {

        requireDraft();

        OrderItem item = findItem(lineId);

        items.remove(item);

        invalidateDiscount();
    }

    public void updateQuantity(
            int lineId,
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

    private OrderItem findItem(int lineId) {

        if (lineId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid line ID");
        }

        for (OrderItem item : items) {

            if (item.getLineId() == lineId) {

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

    public void setCustomerId(int customerId) {

        requireDraft();

        if (customerId < 0) {
            throw new IllegalArgumentException("Invalid customer ID");
        }

        this.customerId = customerId;

        invalidateDiscount();
    }

    public void setTableSessionId(int tableSessionId) {

        requireDraft();

        if (tableSessionId < 0) {
            throw new IllegalArgumentException("Invalid table session ID");
        }

        if (tableSessionId > 0 &&
                type != OrderType.DINE_IN) {

            throw new IllegalArgumentException(
                    "Only dine-in orders use table sessions");
        }

        if (this.tableSessionId != tableSessionId) {
            this.tableSessionId = tableSessionId;
            invalidateDiscount();
        }
    }

    public void setCustomerNotes(String notes) {

        requireDraft();

        String updated = notes == null ? "" : notes;
        if (!updated.equals(this.customerNotes)) {
            this.customerNotes = updated;
            invalidateDiscount();
        }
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
            int policyId,
            int approverId,
            BigDecimal amount,
            int redeemedPoints) {

        requireDraft();

        if (policyId <= 0) {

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

        if (approverId < 0) {
            throw new IllegalArgumentException("Invalid discount approver ID");
        }

        discountRevision++;
        this.discountPolicyId = policyId;
        this.discountApproverId = approverId;

        this.discountAmount = amount;

        this.approvedDiscount =
                this.discountApproverId == 0
                        ? BigDecimal.ZERO : amount;

        this.redeemedPoints = redeemedPoints;
    }

    public void removeDiscount() {

        requireDraft();

        invalidateDiscount();
    }

    private void invalidateDiscount() {
        discountRevision++;

        this.discountAmount = BigDecimal.ZERO;
        this.approvedDiscount = BigDecimal.ZERO;

        this.discountPolicyId = 0;
        this.discountApproverId = 0;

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
                tableSessionId == 0) {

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

    public int getOrderId() {
        return orderId;
    }

    public int getOrderNumber() {
        return orderNumber;
    }

    public String getPickupName() {
        return pickupName;
    }

    public int getCustomerId() {
        return customerId;
    }

    public int getCashierId() {
        return cashierId;
    }

    public int getTableSessionId() {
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

    public int getDiscountPolicyId() {
        return discountPolicyId;
    }

    public int getDiscountApproverId() {
        return discountApproverId;
    }

    public BigDecimal getApprovedDiscount() {
        return approvedDiscount;
    }

    public int getRedeemedPoints() {
        return redeemedPoints;
    }
}
