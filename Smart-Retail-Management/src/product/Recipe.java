package product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Recipe {
    private final String recipeId;
    private String name;
    private final Map<String, RecipeItem> ingredients = new LinkedHashMap<>();

    public Recipe(String recipeId, String name) {
        if (recipeId == null || recipeId.isBlank()) {
            throw new IllegalArgumentException("Recipe ID is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Recipe name is required");
        }
        this.recipeId = recipeId;
        this.name = name.trim();
    }

    public String getRecipeId() { return recipeId; }
    public String getName() { return name; }

    /**
     * Adds an ingredient; if the stock ID already exists, quantities are merged.
     * Checking that the stock ID really exists is done by ProductManager (it has the state).
     */
    public void addIngredient(RecipeItem item) {
        if (item == null) {
            throw new IllegalArgumentException("Ingredient is required");
        }
        RecipeItem old = ingredients.get(item.getStockId());
        if (old == null) {
            ingredients.put(item.getStockId(), item);
        } else {
            ingredients.put(item.getStockId(), new RecipeItem(old.getStockId(),
                    old.getRequiredQuantity().add(item.getRequiredQuantity())));
        }
    }

    /** Removes the ingredient from this (future) recipe version. */
    public void removeIngredient(String stockId) {
        ingredients.remove(stockId);
    }

    public boolean isEmpty() { return ingredients.isEmpty(); }

    /** Independent, read-only copy. */
    public List<RecipeItem> getIngredients() {
        return Collections.unmodifiableList(new ArrayList<>(ingredients.values()));
    }

    /** Base requirements multiplied by servings; returns a new independent list. */
    public List<RecipeItem> calculateRequirements(BigDecimal servings) {
        if (servings == null || servings.signum() <= 0) {
            throw new IllegalArgumentException("Servings must be positive");
        }
        List<RecipeItem> result = new ArrayList<>();
        for (RecipeItem item : ingredients.values()) {
            result.add(new RecipeItem(item.getStockId(), item.calculateQuantity(servings)));
        }
        return result;
    }

    /** Deep copy, so callers cannot change the recipe stored in a variant. */
    public Recipe copy() {
        Recipe c = new Recipe(recipeId, name);
        for (RecipeItem recipeItem : ingredients.values()) {
            c.addIngredient(recipeItem);
        }
        return c;
    }
}