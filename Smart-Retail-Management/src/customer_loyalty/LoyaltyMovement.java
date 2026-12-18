package customer_loyalty;

import java.time.LocalDateTime;
import java.util.Objects;

public class LoyaltyMovement {
     private final String movementId;
    private final String customerId;
    private final String transactionId;
    private final int pointsChange;
    private final String reason;
    private final LocalDateTime timestamp;

    public LoyaltyMovement(
            String movementId,
            String customerId,
            String transactionId,
            int pointsChange,
            String reason,
            LocalDateTime timestamp
    ) {
        if (pointsChange == 0) {
            throw new IllegalArgumentException(
                    "A loyalty movement must change the points balance"
            );
        }

        this.movementId = requireText(movementId, "Movement ID");
        this.customerId = requireText(customerId, "Customer ID");
        this.transactionId = requireText(transactionId, "Transaction ID");
        this.pointsChange = pointsChange;
        this.reason = requireText(reason, "Reason");
        this.timestamp = Objects.requireNonNull(timestamp, "Timestamp is required");
    }

    public String getMovementId() {
        return movementId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public int getPointsChange() {
        return pointsChange;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    private static String requireText(String value, String fieldName) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(fieldName + " is required");
        }

        return value.strip();
    }

}
