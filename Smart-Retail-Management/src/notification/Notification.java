package notification;

import java.time.LocalDateTime;

public class Notification {

    private final String notificationId;
    private final Integer orderId;
    private String title;
    private String message;
    private NotificationType type;
    private NotificationPriority priority;
    private LocalDateTime createdAt;
    private boolean read;

    public Notification(String notificationId,
                        String title,
                        String message,
                        NotificationType type,
                        NotificationPriority priority,
                        LocalDateTime createdAt) {
        this(notificationId, title, message, type, priority, createdAt, null);
    }

    Notification(String notificationId, String title, String message,
                 NotificationType type, NotificationPriority priority,
                 LocalDateTime createdAt, Integer orderId) {

        if (notificationId == null || notificationId.isBlank()) {
            throw new IllegalArgumentException("Notification ID cannot be empty");
        }

        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Title cannot be empty");
        }

        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("Message cannot be empty");
        }

        if (type == null || priority == null || createdAt == null) {
            throw new IllegalArgumentException("Notification fields cannot be null");
        }

        this.notificationId = notificationId;
        this.orderId = orderId;
        this.title = title;
        this.message = message;
        this.type = type;
        this.priority = priority;
        this.createdAt = createdAt;
        this.read = false;
    }

    public String getNotificationId() {
        return notificationId;
    }

    Integer getOrderId() {
        return orderId;
    }

    public String getTitle() {
        return title;
    }

    public String getMessage() {
        return message;
    }

    public NotificationType getType() {
        return type;
    }

    public NotificationPriority getPriority() {
        return priority;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public boolean isRead() {
        return read;
    }

    public void markAsRead() {
        this.read = true;
    }
}
