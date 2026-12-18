package inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;

public enum MeasurementUnit {
    GRAM(Dimension.WEIGHT, BigDecimal.ONE),
    KILOGRAM(Dimension.WEIGHT, new BigDecimal("1000")),
    MILLILITER(Dimension.VOLUME, BigDecimal.ONE),
    LITER(Dimension.VOLUME, new BigDecimal("1000")),
    PIECE(Dimension.COUNT, BigDecimal.ONE);

    public enum Dimension { WEIGHT, VOLUME, COUNT }

    private final Dimension dimension;
    private final BigDecimal factorToBase; // g for weight, ml for volume, piece for count

    MeasurementUnit(Dimension dimension, BigDecimal factorToBase) {
        this.dimension = dimension;
        this.factorToBase = factorToBase;
    }

    public Dimension getDimension() {
        return dimension;
    }

    /** Converts amount from this unit to the target unit (kg/g, L/ml). */
    public BigDecimal convert(BigDecimal amount, MeasurementUnit target) {
        if (amount == null || target == null) {
            throw new IllegalArgumentException("Amount and target unit are required");
        }
        if (this.dimension != target.dimension) {
            throw new IllegalArgumentException(
                    "Incompatible units: " + this + " -> " + target);
        }
        if (this.dimension == Dimension.COUNT
                && amount.stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("Pieces cannot be fractional");
        }
        return amount.multiply(this.factorToBase)
                .divide(target.factorToBase, 6, RoundingMode.HALF_UP);
    }
}