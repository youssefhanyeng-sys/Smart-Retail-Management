package notification;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Objects;
import java.util.function.Supplier;

import kitchen.KitchenTicket;
import order.OrderStatus;
import util.IdGenerator;

public class NotificationService {

    private final NotificationManager manager;
    private final Supplier<Collection<KitchenTicket>> tickets;
    private final IdGenerator ids;

    public NotificationService(NotificationManager manager,
                               Supplier<Collection<KitchenTicket>> tickets,
                               IdGenerator ids) {
        this.manager = Objects.requireNonNull(manager, "Notification manager is required.");
        this.tickets = tickets;
        this.ids = Objects.requireNonNull(ids, "ID generator is required.");
    }

    public void notifyOrderReady(String orderId) {
        final int id;
        try {
            id = Integer.parseInt(orderId == null ? "" : orderId.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("A positive numeric order ID is required.", e);
        }
        if (id <= 0) {
            throw new IllegalArgumentException("A positive numeric order ID is required.");
        }

        Collection<KitchenTicket> current = tickets == null ? null : tickets.get();
        if (current == null) {
            return;
        }

        for (KitchenTicket ticket : current) {
            if (ticket.getOrderId() == id) {
                if (ticket.getStatus() == OrderStatus.READY) {
                    publishReady(ticket);
                }
                return;
            }
        }
    }

    private void publishReady(KitchenTicket ticket) {
        synchronized (manager) {
            for (Notification existing : manager.getAllNotifications()) {
                if (existing.getType() == NotificationType.ORDER_READY
                        && Objects.equals(existing.getOrderId(), ticket.getOrderId())) {
                    return;
                }
            }

            String message = "Order " + ticket.getOrderNumber()
                    + " for " + ticket.getPickupName() + " is ready for pickup.";

            manager.addNotification(new Notification(
                    Integer.toString(ids.nextId(IdGenerator.Category.NOTIFICATION)),
                    "Order ready", message, NotificationType.ORDER_READY,
                    NotificationPriority.LOW, LocalDateTime.now(), ticket.getOrderId()
            ));
        }
    }

    public void checkInventoryAlerts() {
    }

    public void refreshNotifications() {
        checkInventoryAlerts();
    }
}
