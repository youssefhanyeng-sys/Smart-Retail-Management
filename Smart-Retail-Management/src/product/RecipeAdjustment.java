package product;

import java.math.BigDecimal;

public final class RecipeAdjustment {
    private final String stockId;
    private final BigDecimal quantityDelta; // signed: + adds, - removes (per serving)

    public RecipeAdjustment(String stockId, BigDecimal quantityDelta) {
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (quantityDelta == null || quantityDelta.signum() == 0) {
            throw new IllegalArgumentException("Quantity delta must be non-zero");
        }
        this.stockId = stockId;
        this.quantityDelta = quantityDelta;
    }

    public String getStockId() { return stockId; }

    public BigDecimal getQuantityDelta() { return quantityDelta; }
}