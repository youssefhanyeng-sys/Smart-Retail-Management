package product;

import java.math.BigDecimal;

public final class RecipeItem {
    private final String stockId;
    private final BigDecimal requiredQuantity; // per serving, in the stock item's base unit

    public RecipeItem(String stockId, BigDecimal requiredQuantity) {
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (requiredQuantity == null || requiredQuantity.signum() <= 0) {
            throw new IllegalArgumentException("Required quantity must be positive");
        }
        this.stockId = stockId;
        this.requiredQuantity = requiredQuantity;
    }

    public String getStockId() { return stockId; }

    public BigDecimal getRequiredQuantity() { return requiredQuantity; }

    public BigDecimal calculateQuantity(BigDecimal servings) {
        if (servings == null || servings.signum() <= 0) {
            throw new IllegalArgumentException("Servings must be positive");
        }
        return requiredQuantity.multiply(servings);
    }
}