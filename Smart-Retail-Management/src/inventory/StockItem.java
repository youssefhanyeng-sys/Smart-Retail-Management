package inventory;

import java.math.BigDecimal;

public class StockItem {
    private final String stockId;
    private String name;
    private final MeasurementUnit baseUnit;   // storage unit: GRAM, MILLILITER or PIECE
    private BigDecimal reorderLevel;
    private BigDecimal targetLevel;
    private boolean perishable;

    public StockItem(String stockId, String name, MeasurementUnit baseUnit,
                     BigDecimal reorderLevel, BigDecimal targetLevel, boolean perishable) {
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Stock name is required");
        }
        if (baseUnit == null) {
            throw new IllegalArgumentException("Base unit is required");
        }
        if (targetLevel == null || targetLevel.signum() < 0) {
            throw new IllegalArgumentException("Target level must not be negative");
        }
        this.stockId = stockId;
        this.name = name.trim();
        this.baseUnit = baseUnit;
        this.targetLevel = targetLevel;
        this.perishable = perishable;
        updateReorderLevel(reorderLevel);
    }

    /** Must be >= 0 and not above the target level. */
    public void updateReorderLevel(BigDecimal qty) {
        if (qty == null || qty.signum() < 0) {
            throw new IllegalArgumentException("Reorder level must not be negative");
        }
        if (qty.compareTo(targetLevel) > 0) {
            throw new IllegalArgumentException("Reorder level must not exceed target level");
        }
        this.reorderLevel = qty;
    }

    public void updateTargetLevel(BigDecimal target) {
        if (target == null || target.signum() < 0 || target.compareTo(reorderLevel) < 0) {
            throw new IllegalArgumentException("Target level must be >= reorder level");
        }
        this.targetLevel = target;
    }

    public void setName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Stock name is required");
        }
        this.name = name.trim();
    }

    public String getStockId() { return stockId; }
    public String getName() { return name; }
    public MeasurementUnit getBaseUnit() { return baseUnit; }
    public BigDecimal getReorderLevel() { return reorderLevel; }
    public BigDecimal getTargetLevel() { return targetLevel; }
    public boolean isPerishable() { return perishable; }
}