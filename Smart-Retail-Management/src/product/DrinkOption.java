package product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class DrinkOption {
    private final String optionId;
    private String name;
    private BigDecimal extraPrice;
    private int maxSelection;
    private boolean available;
    private final List<RecipeAdjustment> adjustments;

    public DrinkOption(String optionId, String name, BigDecimal extraPrice,
                       int maxSelection, List<RecipeAdjustment> adjustments) {
        if (optionId == null || optionId.isBlank()) {
            throw new IllegalArgumentException("Option ID is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Option name is required");
        }
        if (extraPrice == null || extraPrice.signum() < 0) {
            throw new IllegalArgumentException("Extra price must not be negative");
        }
        if (maxSelection < 1) {
            throw new IllegalArgumentException("Max selection must be at least 1");
        }
        this.optionId = optionId;
        this.name = name.trim();
        this.extraPrice = extraPrice;
        this.maxSelection = maxSelection;
        this.available = true;
        this.adjustments = adjustments == null ? new ArrayList<>() : new ArrayList<>(adjustments);
    }

    public String getOptionId() { return optionId; }
    public String getName() { return name; }
    public int getMaxSelection() { return maxSelection; }
    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }

    /** Extra price per selected occurrence. */
    public BigDecimal getExtraPrice() { return extraPrice; }

    /** Valid when available and 1 <= count <= maxSelection. */
    public boolean validateSelection(int count) {
        return available && count >= 1 && count <= maxSelection;
    }

    /** Signed per-serving recipe modifications. */
    public List<RecipeAdjustment> getAdjustments() {
        return Collections.unmodifiableList(adjustments);
    }
}