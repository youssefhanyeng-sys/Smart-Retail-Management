package inventory;

import java.math.BigDecimal;
import java.time.LocalDate;

public class StockBatch {
    private final String batchId;
    private final String stockId;
    private final String purchaseId;
    private final BigDecimal initialQuantity;
    private BigDecimal remainingQuantity;
    private final BigDecimal unitCost;        // cost per BASE unit
    private final LocalDate receivedDate;
    private final LocalDate expiryDate;       // null only for non-perishable items

    public StockBatch(StockBatch source) {
        this(source.batchId, source.stockId, source.purchaseId, source.initialQuantity,
                source.unitCost, source.receivedDate, source.expiryDate);
        remainingQuantity = source.remainingQuantity;
    }

    public StockBatch(String batchId, String stockId, String purchaseId,
                      BigDecimal initialQuantity, BigDecimal unitCost,
                      LocalDate receivedDate, LocalDate expiryDate) {
        if (batchId == null || batchId.isBlank()) {
            throw new IllegalArgumentException("Batch ID is required");
        }
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (initialQuantity == null || initialQuantity.signum() <= 0) {
            throw new IllegalArgumentException("Initial quantity must be positive");
        }
        if (unitCost == null || unitCost.signum() < 0) {
            throw new IllegalArgumentException("Unit cost must not be negative");
        }
        if (receivedDate == null) {
            throw new IllegalArgumentException("Received date is required");
        }
        if (expiryDate != null && expiryDate.isBefore(receivedDate)) {
            throw new IllegalArgumentException("Expiry date is before received date");
        }
        this.batchId = batchId;
        this.stockId = stockId;
        this.purchaseId = purchaseId;
        this.initialQuantity = initialQuantity;
        this.remainingQuantity = initialQuantity;
        this.unitCost = unitCost;
        this.receivedDate = receivedDate;
        this.expiryDate = expiryDate;
    }

    /** Expiry date is the LAST usable day. No expiry date = never expires. */
    public boolean isExpired(LocalDate today) {
        return expiryDate != null && today.isAfter(expiryDate);
    }

    /** Positive amount, not larger than what remains. */
    public void deduct(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        if (quantity.compareTo(remainingQuantity) > 0) {
            throw new IllegalArgumentException("Not enough stock in batch " + batchId);
        }
        remainingQuantity = remainingQuantity.subtract(quantity);
    }

    /** True when the quantity fits back without exceeding the initial quantity. */
    public boolean canRestore(BigDecimal quantity) {
        return quantity != null && quantity.signum() > 0
                && remainingQuantity.add(quantity).compareTo(initialQuantity) <= 0;
    }

    /**
     * Restores quantity to this original batch. If it would exceed the initial
     * quantity, InventoryManager must create a documented return lot instead.
     */
    public void restore(BigDecimal quantity) {
        if (!canRestore(quantity)) {
            throw new IllegalArgumentException("Cannot restore into batch " + batchId);
        }
        remainingQuantity = remainingQuantity.add(quantity);
    }

    public String getBatchId() { return batchId; }
    public String getStockId() { return stockId; }
    public String getPurchaseId() { return purchaseId; }
    public BigDecimal getInitialQuantity() { return initialQuantity; }
    public BigDecimal getRemainingQuantity() { return remainingQuantity; }
    public BigDecimal getUnitCost() { return unitCost; }
    public LocalDate getReceivedDate() { return receivedDate; }
    public LocalDate getExpiryDate() { return expiryDate; }
}
