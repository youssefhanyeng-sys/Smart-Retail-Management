package product;

import java.math.BigDecimal;

public class DrinkVariant {
    private final String variantId;
    private String sizeName;
    private BigDecimal price;
    private final Recipe recipe;
    private boolean available;

    public DrinkVariant(String variantId, String sizeName, BigDecimal price, Recipe recipe) {
        if (variantId == null || variantId.isBlank()) {
            throw new IllegalArgumentException("Variant ID is required");
        }
        if (sizeName == null || sizeName.isBlank()) {
            throw new IllegalArgumentException("Size name is required");
        }
        if (recipe == null || recipe.isEmpty()) {
            throw new IllegalArgumentException("A variant needs a recipe with ingredients");
        }
        this.variantId = variantId;
        this.sizeName = sizeName.trim();
        this.recipe = recipe.copy();
        this.available = true;
        setPrice(price);
    }

    public String getVariantId() { return variantId; }
    public String getSizeName() { return sizeName; }
    public boolean isAvailable() { return available; }

    /** Replaces the product base price at checkout. */
    public BigDecimal getPrice() { return price; }

    /** Returns a copy, so the stored recipe cannot be changed from outside. */
    public Recipe getRecipe() { return recipe.copy(); }

    /** Future orders only. */
    public void setPrice(BigDecimal price) {
        if (price == null || price.signum() < 0) {
            throw new IllegalArgumentException("Price must not be null or negative");
        }
        this.price = price;
    }

    public void deactivate() {
        this.available = false;
    }
}