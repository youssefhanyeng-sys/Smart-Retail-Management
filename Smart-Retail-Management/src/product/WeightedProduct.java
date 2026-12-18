package product;

import inventory.MeasurementUnit;

import java.math.BigDecimal;

public class WeightedProduct extends Product {
    private static final int MAX_SCALE = 3; // e.g. 0.250 kg

    private final MeasurementUnit sellingUnit;

    /** basePrice is the price per ONE selling unit (e.g. 800 EGP per KILOGRAM). */
    public WeightedProduct(String productId, String sku, String name, String description,
                           String categoryId, BigDecimal basePrice,
                           String imagePath, String stockId,
                           MeasurementUnit sellingUnit) {
        super(productId, sku, name, description, categoryId, basePrice, imagePath, stockId);
        if (sellingUnit == null
                || sellingUnit.getDimension() != MeasurementUnit.Dimension.WEIGHT) {
            throw new IllegalArgumentException("Selling unit must be a weight unit (GRAM or KILOGRAM)");
        }
        this.sellingUnit = sellingUnit;
    }

    public MeasurementUnit getSellingUnit() { return sellingUnit; }

    /** Positive decimal with at most 3 decimal places. */
    @Override
    public boolean validateQuantity(BigDecimal quantity) {
        if (quantity == null || quantity.signum() <= 0) {
            return false;
        }
        return quantity.stripTrailingZeros().scale() <= MAX_SCALE;
    }

    /** Price = price per selling unit x quantity. No rounding here (round at posting). */
    @Override
    public BigDecimal calculatePrice(BigDecimal quantity) {
        if (!validateQuantity(quantity)) {
            throw new IllegalArgumentException("Invalid quantity for weighted product: " + quantity);
        }
        return getBasePrice().multiply(quantity);
    }

    /** Quantity converted to the inventory base unit (grams), for stock deduction. */
    public BigDecimal toBaseQuantity(BigDecimal quantity) {
        return sellingUnit.convert(quantity, MeasurementUnit.GRAM);
    }
}