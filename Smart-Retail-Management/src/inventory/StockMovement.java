package inventory;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public final class StockMovement {
    private final String movementId;
    private final String batchId;
    private final String transactionId;
    private final String saleLineId;       // null unless the movement belongs to a sale line
    private final String employeeId;
    private final MovementType type;
    private final BigDecimal quantityChange; // signed: negative = stock out, positive = stock in
    private final BigDecimal recordedUnitCost;
    private final LocalDateTime timestamp;
    private final String reason;

    public StockMovement(String movementId, String batchId, String transactionId,
                         String saleLineId, String employeeId, MovementType type,
                         BigDecimal quantityChange, BigDecimal recordedUnitCost,
                         LocalDateTime timestamp, String reason) {
        if (movementId == null || movementId.isBlank()) {
            throw new IllegalArgumentException("Movement ID is required");
        }
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("Batch ID is required");
        }
        if (type == null) {
            throw new IllegalArgumentException("Movement type is required");
        }
        if (quantityChange == null || quantityChange.signum() == 0) {
            throw new IllegalArgumentException("Quantity change must be non-zero");
        }
        if (recordedUnitCost == null || recordedUnitCost.signum() < 0) {
            throw new IllegalArgumentException("Recorded unit cost must not be negative");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException("Timestamp is required");
        }
        this.movementId = movementId;
        this.batchId = batchId;
        this.transactionId = transactionId;
        this.saleLineId = saleLineId;
        this.employeeId = employeeId;
        this.type = type;
        this.quantityChange = quantityChange;
        this.recordedUnitCost = recordedUnitCost;
        this.timestamp = timestamp;
        this.reason = reason == null ? "" : reason;
    }

    /** |quantity| x historical unit cost. Direction and type decide the accounting. */
    public BigDecimal getTotalCost() {
        return quantityChange.abs().multiply(recordedUnitCost);
    }

    public String getMovementId() { return movementId; }
    public String getBatchId() { return batchId; }
    public String getTransactionId() { return transactionId; }
    public String getSaleLineId() { return saleLineId; }
    public String getEmployeeId() { return employeeId; }
    public MovementType getType() { return type; }
    public BigDecimal getQuantityChange() { return quantityChange; }
    public BigDecimal getRecordedUnitCost() { return recordedUnitCost; }
    public LocalDateTime getTimestamp() { return timestamp; }
    public String getReason() { return reason; }
}