package inventory;

import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import product.RecipeAdjustment;
import product.RecipeItem;
import product.WeightedProduct;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Aggregated stock needed by an order: stockId -> quantity in the stock BASE unit. */
public final class StockDemand {
    private final Map<String, BigDecimal> required = new LinkedHashMap<>();

    /**
     * Adds a prepared drink: variant recipe + signed option adjustments, per serving,
     * then multiplied by quantity. selectedOptions: optionId -> count.
     */
    public void addMenuItem(MenuItem item, String variantId,
                            Map<String, Integer> selectedOptions, BigDecimal quantity) {
        if (item == null) {
            throw new IllegalArgumentException("Menu item is required");
        }
        if (!item.isSellable()) {
            throw new IllegalArgumentException("Menu item is not available: " + item.getName());
        }
        if (!item.validateQuantity(quantity)) {
            throw new IllegalArgumentException("Invalid quantity: " + quantity);
        }
        DrinkVariant variant = item.findVariant(variantId);
        if (variant == null || !variant.isAvailable()) {
            throw new IllegalArgumentException("Variant not available: " + variantId);
        }
        Map<String, Integer> selected = selectedOptions == null ? Map.of() : selectedOptions;

        // 1) validate every group (membership, min/max) and index the options
        Map<String, DrinkOption> optionById = new HashMap<>();
        for (OptionGroup group : item.getOptionGroups()) {
            Map<String, Integer> subset = new HashMap<>();
            for (DrinkOption option : group.getOptions()) {
                optionById.put(option.getOptionId(), option);
                Integer count = selected.get(option.getOptionId());
                if (count != null && count != 0) {
                    subset.put(option.getOptionId(), count);
                }
            }
            if (!group.validateSelection(subset)) {
                throw new IllegalArgumentException("Invalid selection for group: " + group.getGroupName());
            }
        }
        for (Map.Entry<String, Integer> e : selected.entrySet()) {
            int count = e.getValue() == null ? 0 : e.getValue();
            if (count < 0) {
                throw new IllegalArgumentException("Negative option count: " + e.getKey());
            }
            if (count > 0 && !optionById.containsKey(e.getKey())) {
                throw new IllegalArgumentException("Unknown option: " + e.getKey());
            }
        }

        // 2) per-serving requirement = base recipe + signed adjustments (all added first)
        Map<String, BigDecimal> perServing = new LinkedHashMap<>();
        for (RecipeItem ri : variant.getRecipe().getIngredients()) {
            perServing.put(ri.getStockId(),
                    perServing.getOrDefault(ri.getStockId(), BigDecimal.ZERO).add(ri.getRequiredQuantity()));
        }
        for (Map.Entry<String, Integer> e : selected.entrySet()) {
            int count = e.getValue() == null ? 0 : e.getValue();
            if (count == 0) continue;
            for (RecipeAdjustment adj : optionById.get(e.getKey()).getAdjustments()) {
                perServing.put(adj.getStockId(),
                        perServing.getOrDefault(adj.getStockId(), BigDecimal.ZERO)
                                .add(adj.getQuantityDelta().multiply(BigDecimal.valueOf(count))));
            }
        }
        for (Map.Entry<String, BigDecimal> e : perServing.entrySet()) {
            if (e.getValue().signum() < 0) {
                throw new IllegalArgumentException(
                        "Options remove more than the recipe contains: " + e.getKey());
            }
        }

        // 3) multiply by number of drinks and merge into the total
        for (Map.Entry<String, BigDecimal> e : perServing.entrySet()) {
            if (e.getValue().signum() > 0) {
                add(e.getKey(), e.getValue().multiply(quantity));
            }
        }
    }

    /** Adds a retail product linked to a stock item (e.g. beans by weight, mug by piece). */
    public void addDirectStock(Product product, BigDecimal quantity) {
        if (product == null) {
            throw new IllegalArgumentException("Product is required");
        }
        if (product instanceof MenuItem) {
            throw new IllegalArgumentException("Use addMenuItem for prepared drinks");
        }
        if (!product.isSellable()) {
            throw new IllegalArgumentException("Product is not available: " + product.getName());
        }
        if (!product.validateQuantity(quantity)) {
            throw new IllegalArgumentException("Invalid quantity: " + quantity);
        }
        if (product.getStockId() == null) {
            throw new IllegalArgumentException("Product has no linked stock item");
        }
        BigDecimal base = (product instanceof WeightedProduct) ? ((WeightedProduct) product).toBaseQuantity(quantity) : quantity;
        add(product.getStockId(), base);
    }

    public void add(String stockId, BigDecimal quantity) {
        if (stockId == null || stockId.isBlank()) {
            throw new IllegalArgumentException("Stock ID is required");
        }
        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Quantity must be positive");
        }
        required.put(stockId, required.getOrDefault(stockId, BigDecimal.ZERO).add(quantity));
    }

    public Map<String, BigDecimal> asMap() {
        return Collections.unmodifiableMap(required);
    }
}