package product;

import java.math.BigDecimal;

public class UnitProduct extends Product {

    public UnitProduct(String productId, String sku, String name, String description,
                       String categoryId, BigDecimal basePrice,
                       String imagePath, String stockId) {
        super(productId, sku, name, description, categoryId, basePrice, imagePath, stockId);
    }

    /** Accepts strictly positive whole numbers only. */
    @Override
    public boolean validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            return false;
        }
        return quantity.stripTrailingZeros().scale() <= 0;
    }

    @Override
    public BigDecimal calculatePrice(BigDecimal quantity) {
        if (!validateQuantity(quantity)) {
            throw new IllegalArgumentException("Invalid quantity for unit product: " + quantity);
        }
        return getBasePrice().multiply(quantity);
    }
}