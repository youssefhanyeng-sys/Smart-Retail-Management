package kitchen;

import order.OrderStatus;

import java.time.LocalDateTime;
import java.time.Duration;

public class KitchenTicket {

    private final int ticketId;
    private final int orderId;
    private final int orderNumber;
    private final String pickupName;
    private final int tableNumber; // 0 means takeaway / no table

    private int assignedBaristaId;

    private final LocalDateTime queuedAt;
    private LocalDateTime startedAt;
    private LocalDateTime readyAt;

    private OrderStatus status;

    public KitchenTicket(int ticketId,
                         int orderId,
                         int orderNumber,
                         String pickupName,
                         int tableNumber,
                         LocalDateTime queuedAt) {

        if (ticketId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid ticket ID");
        }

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
                    "Invalid pickup name");
        }

        if (tableNumber < 0) {
            throw new IllegalArgumentException("Invalid table number");
        }

        if (queuedAt == null) {
            throw new IllegalArgumentException(
                    "Invalid queue timestamp");
        }

        this.ticketId = ticketId;
        this.orderId = orderId;
        this.orderNumber = orderNumber;
        this.pickupName = pickupName;
        this.tableNumber = tableNumber;
        this.queuedAt = queuedAt;

        this.assignedBaristaId = 0;
        this.startedAt = null;
        this.readyAt = null;

        this.status = OrderStatus.PAID;
    }

    // Preserve the original timestamps when returning a snapshot to the UI.
    KitchenTicket(KitchenTicket original) {
        this(original.ticketId, original.orderId, original.orderNumber,
                original.pickupName, original.tableNumber, original.queuedAt);
        this.assignedBaristaId = original.assignedBaristaId;
        this.startedAt = original.startedAt;
        this.readyAt = original.readyAt;
        this.status = original.status;
    }

    public void assignBarista(int employeeId) {

        if (employeeId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid barista ID");
        }

        if (status != OrderStatus.PAID) {
            throw new IllegalStateException(
                    "Ticket is no longer pending");
        }

        this.assignedBaristaId = employeeId;
    }

    public void startPreparation() {

        if (status != OrderStatus.PAID) {
            throw new IllegalStateException(
                    "Ticket must be paid before preparation");
        }

        if (assignedBaristaId == 0) {
            throw new IllegalStateException(
                    "Assign a barista first");
        }

        LocalDateTime now = LocalDateTime.now();

        if (now.isBefore(queuedAt)) {
            throw new IllegalStateException(
                    "Invalid preparation start time");
        }

        this.startedAt = now;
        this.status = OrderStatus.PREPARING;
    }

    public void markReady() {

        if (status != OrderStatus.PREPARING) {
            throw new IllegalStateException(
                    "Ticket must be preparing first");
        }

        LocalDateTime now = LocalDateTime.now();

        if (now.isBefore(startedAt)) {
            throw new IllegalStateException(
                    "Invalid preparation end time");
        }

        this.readyAt = now;
        this.status = OrderStatus.READY;
    }

    public void markCompleted() {

        if (status != OrderStatus.READY) {
            throw new IllegalStateException(
                    "Ticket must be ready before completion");
        }

        this.status = OrderStatus.COMPLETED;
    }

    public long getPreparationMinutes() {

        if (startedAt == null) {
            return 0;
        }

        LocalDateTime endTime;

        if (readyAt == null) {
            endTime = LocalDateTime.now();
        } else {
            endTime = readyAt;
        }

        return Math.max(0,
                Duration.between(startedAt, endTime)
                        .toMinutes());
    }

    public int getTicketId() {
        return ticketId;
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

    public int getTableNumber() {
        return tableNumber;
    }

    public int getAssignedBaristaId() {
        return assignedBaristaId;
    }

    public LocalDateTime getQueuedAt() {
        return queuedAt;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getReadyAt() {
        return readyAt;
    }

    public OrderStatus getStatus() {
        return status;
    }
}
