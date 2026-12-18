
package notification;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class NotificationManager {

    private final List<Notification> notifications = new ArrayList<>();


    public void addNotification(Notification notification) {

        if (notification == null) {
            throw new IllegalArgumentException(
                    "Notification cannot be null"
            );
        }

        for (Notification existing : notifications) {
            if (existing.getNotificationId().equals(
                    notification.getNotificationId())) {

                throw new IllegalArgumentException(
                        "Duplicate notification ID"
                );
            }
        }

        notifications.add(notification);
    }


    public List<Notification> getAllNotifications() {

        List<Notification> result = new ArrayList<>(notifications);

        result.sort(
                Comparator.comparing(
                        (Notification n) -> n.getPriority().ordinal()
                ).reversed().thenComparing(
                        Notification::getCreatedAt,
                        Comparator.reverseOrder()
                )
        );

        return result;
    }


    public List<Notification> getNotificationsByPriority(
            NotificationPriority priority) {

        List<Notification> result = new ArrayList<>();

        for (Notification notification : notifications) {
            if (notification.getPriority() == priority) {
                result.add(notification);
            }
        }

        result.sort(
                Comparator.comparing(
                        Notification::getCreatedAt,
                        Comparator.reverseOrder()
                )
        );

        return result;
    }


    public List<Notification> getUnreadNotifications() {

        List<Notification> result = new ArrayList<>();

        for (Notification notification : notifications) {
            if (!notification.isRead()) {
                result.add(notification);
            }
        }

        return result;
    }


    public int getUnreadCount() {

        int count = 0;

        for (Notification notification : notifications) {
            if (!notification.isRead()) {
                count++;
            }
        }

        return count;
    }


    public boolean markNotificationAsRead(String notificationId) {

        for (Notification notification : notifications) {
            if (notification.getNotificationId().equals(notificationId)) {
                notification.markAsRead();
                return true;
            }
        }

        return false;
    }


    public boolean removeNotification(String notificationId) {

        return notifications.removeIf(
                notification ->
                        notification.getNotificationId().equals(notificationId)
        );
    }

    public boolean markAsRead(String notificationId) {

        for (Notification notification : notifications) {
            if (notification.getNotificationId().equals(notificationId)) {
                notification.markAsRead();
                return true;
            }
        }

        return false;
    }

    public void markAllAsRead() {

        for (Notification notification : notifications) {
            notification.markAsRead();
        }
    }

}
