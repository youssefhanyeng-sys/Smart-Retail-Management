package order;

import inventory.StockDemand;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import product.RecipeItem;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OrderItem {

    private final String lineId;
    private final Product product;

    private DrinkVariant selectedVariant;
    private BigDecimal quantity;

    private final List<SelectedOption> options;

    private final String specialInstructions;

    private BigDecimal priceSnapshot;

    public OrderItem(String lineId,
                     Product product,
                     BigDecimal quantity,
                     String specialInstructions) {

        if (lineId == null || lineId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid order line ID");
        }

        if (product == null) {
            throw new IllegalArgumentException(
                    "Product is required");
        }

        if (!product.isSellable()) {
            throw new IllegalArgumentException(
                    "Product is not available");
        }

        this.lineId = lineId;
        this.product = product;
        this.selectedVariant = null;

        this.options = new ArrayList<>();

        this.specialInstructions =
                specialInstructions == null
                        ? "" : specialInstructions;

        setQuantity(quantity);

        refreshPriceSnapshot();
    }

    // Copy constructor for defensive copying

    OrderItem(OrderItem original) {

        this.lineId = original.lineId;
        this.product = original.product;
        this.selectedVariant = original.selectedVariant;
        this.quantity = original.quantity;

        this.options = new ArrayList<>(original.options);

        this.specialInstructions =
                original.specialInstructions;

        this.priceSnapshot = original.priceSnapshot;
    }

    public void setQuantity(BigDecimal quantity) {

        if (!product.validateQuantity(quantity)) {
            throw new IllegalArgumentException(
                    "Invalid product quantity");
        }

        this.quantity = quantity;
    }

    public void selectVariant(DrinkVariant variant) {

        if (!(product instanceof MenuItem menuItem)) {
            throw new IllegalArgumentException(
                    "Only menu items support drink variants");
        }

        if (variant == null || !variant.isAvailable()) {
            throw new IllegalArgumentException(
                    "Variant is not available");
        }

        if (menuItem.findVariant(variant.getVariantId())
                != variant) {

            throw new IllegalArgumentException(
                    "Variant does not belong to this product");
        }

        this.selectedVariant = variant;

        refreshPriceSnapshot();
    }

    public void addOption(SelectedOption selection) {

        if (selection == null) {
            throw new IllegalArgumentException(
                    "Selected option is required");
        }

        DrinkOption option = selection.getOption();

        OptionGroup group = findOptionGroup(option);

        if (!option.validateSelection(
                selection.getQuantity())) {

            throw new IllegalArgumentException(
                    "Invalid option quantity or availability");
        }

        long totalSelections = selection.getQuantity();

        for (SelectedOption existing : options) {

            if (existing.getOption().getOptionId()
                    .equals(option.getOptionId())) {

                throw new IllegalArgumentException(
                        "Duplicate selected option");
            }

            if (group.getOptions().contains(
                    existing.getOption())) {

                totalSelections += existing.getQuantity();
            }
        }

        if (totalSelections > group.getMaxSelections()) {

            throw new IllegalArgumentException(
                    "Option group maximum exceeded");
        }

        options.add(selection);

        refreshPriceSnapshot();
    }

    public void removeOption(String optionId) {

        if (optionId == null || optionId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid option ID");
        }

        boolean removed = options.removeIf(
                selection -> selection.getOption()
                        .getOptionId().equals(optionId)
        );

        if (!removed) {
            throw new IllegalArgumentException(
                    "Selected option not found");
        }

        refreshPriceSnapshot();
    }

    private OptionGroup findOptionGroup(DrinkOption option) {

        if (!(product instanceof MenuItem menuItem)) {
            throw new IllegalArgumentException(
                    "Product does not support options");
        }

        OptionGroup matchedGroup = null;

        for (OptionGroup group : menuItem.getOptionGroups()) {

            for (DrinkOption allowed : group.getOptions()) {

                if (allowed.getOptionId()
                        .equals(option.getOptionId())) {

                    if (allowed != option ||
                            matchedGroup != null) {

                        throw new IllegalArgumentException(
                                "Invalid or ambiguous option");
                    }

                    matchedGroup = group;
                }
            }
        }

        if (matchedGroup == null) {
            throw new IllegalArgumentException(
                    "Option does not belong to this product");
        }

        return matchedGroup;
    }

    public BigDecimal calculateCurrentUnitPrice() {

        BigDecimal unitPrice;

        if (selectedVariant == null) {

            unitPrice = product.getBasePrice();

        } else {

            unitPrice = selectedVariant.getPrice();
        }

        for (SelectedOption selection : options) {

            unitPrice = unitPrice.add(
                    selection.calculateExtraPrice()
            );
        }

        return unitPrice;
    }

    private void refreshPriceSnapshot() {

        priceSnapshot = calculateCurrentUnitPrice();
    }

    public BigDecimal calculateUnitPrice() {

        return priceSnapshot;
    }

    public BigDecimal calculateSubtotal() {

        return calculateUnitPrice().multiply(quantity);
    }

    public List<RecipeItem> getRecipeRequirements() {

        StockDemand demand = new StockDemand();

        if (product instanceof MenuItem menuItem) {

            if (selectedVariant == null) {
                throw new IllegalStateException(
                        "Select a drink variant first");
            }

            if (menuItem.findVariant(
                    selectedVariant.getVariantId())
                    != selectedVariant) {

                throw new IllegalStateException(
                        "Invalid selected variant");
            }

            Map<String, Integer> selections =
                    new LinkedHashMap<>();

            for (SelectedOption selection : options) {

                findOptionGroup(selection.getOption());

                selections.put(
                        selection.getOption().getOptionId(),
                        selection.getQuantity()
                );
            }

            demand.addMenuItem(
                    menuItem,
                    selectedVariant.getVariantId(),
                    selections,
                    quantity
            );

        } else {

            demand.addDirectStock(product, quantity);
        }

        List<RecipeItem> requirements =
                new ArrayList<>();

        for (Map.Entry<String, BigDecimal> entry
                : demand.asMap().entrySet()) {

            requirements.add(
                    new RecipeItem(
                            entry.getKey(),
                            entry.getValue()
                    )
            );
        }

        return List.copyOf(requirements);
    }

    public String getLineId() {

        return lineId;
    }

    public Product getProduct() {

        return product;
    }

    public DrinkVariant getSelectedVariant() {

        return selectedVariant;
    }

    public BigDecimal getQuantity() {

        return quantity;
    }

    public List<SelectedOption> getOptions() {

        return List.copyOf(options);
    }

    public String getSpecialInstructions() {

        return specialInstructions;
    }

    public BigDecimal getPriceSnapshot() {

        return priceSnapshot;
    }
}