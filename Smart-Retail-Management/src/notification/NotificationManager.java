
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
                new Comparator<Notification>() {
                    @Override
                    public int compare(Notification first, Notification second) {
                        int result = Integer.compare(second.getPriority().ordinal(), first.getPriority().ordinal());
                        if (result != 0) {
                            return result;
                        }
                        return second.getCreatedAt().compareTo(first.getCreatedAt());
                    }
                }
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
                new Comparator<Notification>() {
                    @Override
                    public int compare(Notification first, Notification second) {
                        return second.getCreatedAt().compareTo(first.getCreatedAt());
                    }
                }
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

        boolean removed = false;

        for (int i = notifications.size() - 1; i >= 0; i--) {
            if (notifications.get(i).getNotificationId().equals(notificationId)) {
                notifications.remove(i);
                removed = true;
            }
        }

        return removed;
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
