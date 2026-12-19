
package notification;

import inventory.InventoryAlert;
import inventory.InventoryManager;
import kitchen.KitchenTicket;
import order.OrderStatus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public class NotificationService {

    private static final String INVENTORY_PREFIX = "INVENTORY-";

    private final NotificationManager manager;
    private final Supplier<Collection<KitchenTicket>> tickets;
    private final InventoryManager inventoryManager;

    public NotificationService(
            NotificationManager manager,
            Supplier<Collection<KitchenTicket>> tickets) {
        this(manager, tickets, null);
    }

    public NotificationService(
            NotificationManager manager,
            Supplier<Collection<KitchenTicket>> tickets,
            InventoryManager inventoryManager) {

        if (manager == null) {
            throw new IllegalArgumentException(
                    "NotificationManager is required.");
        }

        this.manager = manager;
        this.tickets = tickets;
        this.inventoryManager = inventoryManager;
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
            // Ticket IDs are ints; compare as text so "7" matches order 7.
            if (orderId.strip().equals(Integer.toString(ticket.getOrderId()))) {
                matchingTicket = ticket;
                break;
            }
        }

        if (matchingTicket == null
                || matchingTicket.getStatus() != OrderStatus.READY) {
            return;
        }

        String notificationId = "ORDER_READY-" + orderId;

        for (Notification notification : manager.getAllNotifications()) {
            if (notificationId.equals(notification.getNotificationId())) {
                return;
            }
        }

        Notification notification = new Notification(
                notificationId,
                "Order ready",
                "Order " + matchingTicket.getOrderNumber()
                        + " for " + matchingTicket.getPickupName()
                        + " is ready for pickup.",
                NotificationType.ORDER_READY,
                NotificationPriority.LOW,
                java.time.LocalDateTime.now()
        );

        manager.addNotification(notification);
    }

    public void checkInventoryAlerts() {
        checkInventoryAlerts(7);
    }

    /** Low stock and expiry alerts, warning {@code expiryWarningDays} days ahead (the shop setting). */
    public void checkInventoryAlerts(int expiryWarningDays) {

        if (inventoryManager == null) {
            return;
        }

        List<InventoryAlert> alerts = new ArrayList<>();
        alerts.addAll(inventoryManager.getLowStockAlerts());
        alerts.addAll(inventoryManager.getExpiryAlerts(expiryWarningDays));

        Set<String> activeNotificationIds = new HashSet<>();

        for (InventoryAlert alert : alerts) {
            NotificationType type = getNotificationType(
                    alert.getAlertType());

            if (type == null) {
                continue;
            }

            String notificationId =
                    INVENTORY_PREFIX + alert.getAlertId();

            activeNotificationIds.add(notificationId);

            boolean exists = false;

            for (Notification existing : manager.getAllNotifications()) {
                if (notificationId.equals(existing.getNotificationId())) {
                    exists = true;
                    break;
                }
            }

            if (!exists) {
                manager.addNotification(new Notification(
                        notificationId,
                        getTitle(type),
                        alert.getMessage(),
                        type,
                        getPriority(type),
                        alert.getCreatedAt()
                ));
            }
        }

        for (Notification notification : manager.getAllNotifications()) {
            String id = notification.getNotificationId();

            if (id.startsWith(INVENTORY_PREFIX)
                    && !activeNotificationIds.contains(id)) {
                manager.removeNotification(id);
            }
        }
    }

    public void refreshNotifications() {
        checkInventoryAlerts();
    }

    private NotificationType getNotificationType(String alertType) {

        if (InventoryAlert.LOW_STOCK.equals(alertType)) {
            return NotificationType.LOW_STOCK;
        }

        if (InventoryAlert.EXPIRING_SOON.equals(alertType)) {
            return NotificationType.EXPIRING_SOON;
        }

        if (InventoryAlert.EXPIRED.equals(alertType)) {
            return NotificationType.EXPIRED;
        }

        if ("OUT_OF_STOCK".equals(alertType)) {
            return NotificationType.OUT_OF_STOCK;
        }

        return null;
    }

    private String getTitle(NotificationType type) {

        if (type == NotificationType.LOW_STOCK) {
            return "Low stock";
        }

        if (type == NotificationType.EXPIRING_SOON) {
            return "Expiring soon";
        }

        if (type == NotificationType.EXPIRED) {
            return "Expired item";
        }

        if (type == NotificationType.OUT_OF_STOCK) {
            return "Out of stock";
        }

        return "Inventory alert";
    }

    private NotificationPriority getPriority(NotificationType type) {

        if (type == NotificationType.LOW_STOCK
                || type == NotificationType.EXPIRED
                || type == NotificationType.OUT_OF_STOCK) {
            return NotificationPriority.HIGH;
        }

        return NotificationPriority.MEDIUM;
    }
}
