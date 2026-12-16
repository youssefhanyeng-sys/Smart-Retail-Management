package transaction.purchase;

import java.math.BigDecimal;
import java.time.LocalDate;

public final class PurchaseItem {
    private final String stockId;
    private final BigDecimal quantity;   // normalized to the stock item's BASE unit
    private final BigDecimal unitCost;   // cost per BASE unit
    private final LocalDate expiryDate;  // null only for non-perishable items

    public PurchaseItem(String stockId, BigDecimal quantity,
                        BigDecimal unitCost, LocalDate expiryDate) {
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        if (unitCost == null || unitCost.signum() < 0) {
            throw new IllegalArgumentException("Unit cost must not be negative");
        }
        this.stockId = stockId;
        this.quantity = quantity;
        this.unitCost = unitCost;
        this.expiryDate = expiryDate;
    }

    /** Quantity x cost per base unit. No rounding here (round at posting). */
    public BigDecimal calculateSubtotal() {
        return quantity.multiply(unitCost);
    }

    public String getStockId() { return stockId; }
    public BigDecimal getQuantity() { return quantity; }
    public BigDecimal getUnitCost() { return unitCost; }
    public LocalDate getExpiryDate() { return expiryDate; }
}