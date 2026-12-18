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

    // Preserve original timestamps for both UI and persistence snapshots.
    public KitchenTicket(KitchenTicket source) {
        this(source.ticketId, source.orderId, source.orderNumber, source.pickupName,
                source.tableNumber, source.queuedAt);
        assignedBaristaId = source.assignedBaristaId;
        startedAt = source.startedAt;
        readyAt = source.readyAt;
        status = source.status;
    }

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

    public static KitchenTicket restore(int id, int orderId, int number, String name, int table,
                                        LocalDateTime queued, int barista, LocalDateTime started,
                                        LocalDateTime ready, OrderStatus status) {
        KitchenTicket ticket = new KitchenTicket(id, orderId, number, name, table, queued);
        if (barista != 0) ticket.assignBarista(barista);
        boolean prepared = status == OrderStatus.READY || status == OrderStatus.COMPLETED;
        if ((status != OrderStatus.PAID && status != OrderStatus.PREPARING && !prepared)
                || (started != null) != (status != OrderStatus.PAID) || (ready != null) != prepared
                || (started != null && (barista == 0 || started.isBefore(queued)))
                || (ready != null && ready.isBefore(started))) {
            throw new IllegalArgumentException("Invalid kitchen history");
        }
        ticket.startedAt = started;
        ticket.readyAt = ready;
        ticket.status = status;
        return ticket;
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
