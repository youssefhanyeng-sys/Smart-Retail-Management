
package customer_loyalty;

import java.time.LocalDateTime;
import java.util.Objects;

public class LoyaltyMovement {

    private final int movementId;
    private final int customerId;
    private final int transactionId;
    private final int pointsChange;
    private final String reason;
    private final LocalDateTime timestamp;

    public LoyaltyMovement(
            int movementId,
            int customerId,
            int transactionId,
            int pointsChange,
            String reason,
            LocalDateTime timestamp
    ) {

        if (pointsChange == 0) {
            throw new IllegalArgumentException(
                    "A loyalty movement must change the points balance"
            );
        }

        this.movementId = requireId(movementId, "Movement ID");
        this.customerId = requireId(customerId, "Customer ID");
        this.transactionId = requireId(transactionId, "Transaction ID");

        this.pointsChange = pointsChange;
        this.reason = requireText(reason, "Reason");

        this.timestamp = Objects.requireNonNull(
                timestamp, "Timestamp is required"
        );
    }

    public int getMovementId() {
        return movementId;
    }

    public int getCustomerId() {
        return customerId;
    }

    public int getTransactionId() {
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

    private static int requireId(int value, String fieldName) {

        if (value <= 0) {
            throw new IllegalArgumentException(
                    fieldName + " must be positive"
            );
        }

        return value;
    }

    private static String requireText(String value, String fieldName) {

        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(
                    fieldName + " is required"
            );
        }

        return value.strip();
    }
}
