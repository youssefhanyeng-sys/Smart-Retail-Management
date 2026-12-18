package inventory;

import java.time.LocalDateTime;

public class InventoryAlert {
    public static final String LOW_STOCK = "LOW_STOCK";
    public static final String EXPIRING_SOON = "EXPIRING_SOON";
    public static final String EXPIRED = "EXPIRED";

    private final String alertId;
    private final String stockId;
    private final String batchId;      // null for low-stock alerts
    private final String alertType;
    private final String message;
    private final LocalDateTime createdAt;
    private boolean resolved;

    public InventoryAlert(String alertId, String stockId, String batchId,
                          String alertType, String message, LocalDateTime createdAt) {
        if (alertId == null || alertId.isBlank()) {
            throw new IllegalArgumentException("Alert ID is required");
        }
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (alertType == null || alertType.isBlank()) {
            throw new IllegalArgumentException("Alert type is required");
        }
        this.alertId = alertId;
        this.stockId = stockId;
        this.batchId = batchId;
        this.alertType = alertType;
        this.message = message == null ? "" : message;
        this.createdAt = createdAt == null ? LocalDateTime.now() : createdAt;
        this.resolved = false;
    }

    /** Alerts are recomputed from stock; this only matters if alerts are persisted. */
    public void markResolved() {
        this.resolved = true;
    }

    public String getAlertId() { return alertId; }
    public String getStockId() { return stockId; }
    public String getBatchId() { return batchId; }
    public String getAlertType() { return alertType; }
    public String getMessage() { return message; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public boolean isResolved() { return resolved; }
}