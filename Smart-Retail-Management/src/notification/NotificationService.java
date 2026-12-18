
package notification;

import kitchen.KitchenTicket;
import order.OrderStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.function.Supplier;

public class NotificationService {

    private final NotificationManager manager;
    private final Supplier<Collection<KitchenTicket>> tickets;

    public NotificationService(
            NotificationManager manager,
            Supplier<Collection<KitchenTicket>> tickets) {

        if (manager == null) {
            throw new IllegalArgumentException(
                    "NotificationManager is required.");
        }

        this.manager = manager;
        this.tickets = tickets;
    }

    public void notifyOrderReady(String orderId) {

        if (orderId == null || orderId.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Order ID is required.");
        }

        if (tickets == null) {
            return;
        }

        Collection<KitchenTicket> currentTickets = tickets.get();

        if (currentTickets == null) {
            return;
        }

        KitchenTicket matchingTicket = null;

        for (KitchenTicket ticket : currentTickets) {
            if (orderId.equals(ticket.getOrderId())) {
                matchingTicket = ticket;
                break;
            }
        }

        if (matchingTicket == null) {
            return;
        }

        if (matchingTicket.getStatus() != OrderStatus.READY) {
            return;
        }

        String notificationId = "ORDER_READY-" + orderId;

        for (Notification notification : manager.getAllNotifications()) {
            if (notificationId.equals(
                    notification.getNotificationId())) {
                return;
            }
        }

        String message = "Order "
                + matchingTicket.getOrderNumber()
                + " for "
                + matchingTicket.getPickupName()
                + " is ready for pickup.";

        Notification notification = new Notification(
                notificationId,
                "Order ready",
                message,
                NotificationType.ORDER_READY,
                NotificationPriority.LOW,
                LocalDateTime.now()
        );

        manager.addNotification(notification);
    }

    public void checkInventoryAlerts() {
    }

    public void refreshNotifications() {
        checkInventoryAlerts();
    }
}
