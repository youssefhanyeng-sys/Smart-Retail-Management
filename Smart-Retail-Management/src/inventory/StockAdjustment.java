package inventory;

import transaction.Transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Waste, damage, expiry disposal or authorized correction against one lot. */
public class StockAdjustment extends Transaction {
    private final String stockId;
    private final String batchId;
    private final BigDecimal quantityChange;  // signed: negative = waste/loss, positive = correction
    private final String reason;
    private final MovementType movementType;  // WASTE or ADJUSTMENT
    private final BigDecimal recordedCost;    // |quantity| x the lot's historical unit cost

    public StockAdjustment(int transactionId, int employeeId, LocalDateTime timestamp,
                           String stockId, String batchId, BigDecimal quantityChange,
                           String reason, MovementType movementType, BigDecimal recordedCost) {
        super(transactionId, employeeId, timestamp);
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("Batch ID is required");
        }
        if (quantityChange == null || quantityChange.signum() == 0) {
            throw new IllegalArgumentException("Quantity change must be non-zero");
        }
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A reason is required");
        }
        if (movementType != MovementType.WASTE && movementType != MovementType.ADJUSTMENT) {
            throw new IllegalArgumentException("Type must be WASTE or ADJUSTMENT");
        }
        if (movementType == MovementType.WASTE && quantityChange.signum() > 0) {
            throw new IllegalArgumentException("Waste must reduce stock");
        }
        if (recordedCost == null || recordedCost.signum() < 0) {
            throw new IllegalArgumentException("Recorded cost must not be negative");
        }
        this.stockId = stockId;
        this.batchId = batchId;
        this.quantityChange = quantityChange;
        this.reason = reason.trim();
        this.movementType = movementType;
        this.recordedCost = recordedCost;
    }

    /** Absolute cost; reports use direction and type to decide the treatment. */
    @Override
    public BigDecimal getTotal() { return recordedCost.abs(); }

    @Override
    public String getTransactionType() { return "STOCK_ADJUSTMENT"; }

    public String getStockId() { return stockId; }
    public String getBatchId() { return batchId; }
    public BigDecimal getQuantityChange() { return quantityChange; }
    public String getReason() { return reason; }
    public MovementType getMovementType() { return movementType; }
    public BigDecimal getRecordedCost() { return recordedCost; }
}
