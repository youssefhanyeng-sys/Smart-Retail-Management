package kitchen;

import order.OrderStatus;

import java.time.LocalDateTime;
import java.time.Duration;

public class KitchenTicket {

    private final String ticketId;
    private final String orderId;
    private final String orderNumber;
    private final String pickupName;
    private final String tableNumber;

    private String assignedBaristaId;

    private final LocalDateTime queuedAt;
    private LocalDateTime startedAt;
    private LocalDateTime readyAt;

    private OrderStatus status;

    public KitchenTicket(String ticketId,
                         String orderId,
                         String orderNumber,
                         String pickupName,
                         String tableNumber,
                         LocalDateTime queuedAt) {

        if (ticketId == null || ticketId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid ticket ID");
        }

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
                    "Invalid pickup name");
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

        this.assignedBaristaId = null;
        this.startedAt = null;
        this.readyAt = null;

        this.status = OrderStatus.PAID;
    }

    public void assignBarista(String employeeId) {

        if (employeeId == null || employeeId.isBlank()) {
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

        if (assignedBaristaId == null) {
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

    public String getTicketId() {
        return ticketId;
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

    public String getTableNumber() {
        return tableNumber;
    }

    public String getAssignedBaristaId() {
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
