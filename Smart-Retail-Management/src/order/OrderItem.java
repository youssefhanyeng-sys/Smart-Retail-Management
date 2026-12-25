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
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class OrderItem {

    private final int lineId;
    private final Product product;

    private DrinkVariant selectedVariant;
    private BigDecimal quantity;

    private final List<SelectedOption> options;

    private final String specialInstructions;

    private BigDecimal priceSnapshot;

    public OrderItem(int lineId,
                     Product product,
                     BigDecimal quantity,
                     String specialInstructions) {

        if (lineId <= 0) {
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

    /** Stored lines may refer to products and variants that have since been retired. */
    public OrderItem(int id, Product product, BigDecimal quantity, String notes, BigDecimal price,
                     String variantId, List<SelectedOption> selections) {
        if (id <= 0 || product == null || price.signum() < 0) throw new IllegalArgumentException("Invalid line");
        this.lineId = id;
        this.product = product;
        this.specialInstructions = notes;
        this.priceSnapshot = price;
        setQuantity(quantity);
        options = new ArrayList<>(selections);
        if (variantId != null) {
            if (!(product instanceof MenuItem) || ((MenuItem) product).findVariant(variantId) == null) {
                throw new IllegalArgumentException("Unknown variant");
            }
            MenuItem menu = (MenuItem) product;
            selectedVariant = menu.findVariant(variantId);
        }
        HashSet<String> seen = new java.util.HashSet<String>();
        for (SelectedOption selection : options) {
            findOptionGroup(selection.getOption());
            if (!seen.add(selection.getOption().getOptionId())) throw new IllegalArgumentException("Duplicate option");
        }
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

    OrderItem(OrderItem source, Product copiedProduct) {
        lineId = source.lineId;
        product = copiedProduct;
        quantity = source.quantity;
        specialInstructions = source.specialInstructions;
        priceSnapshot = source.priceSnapshot;
        options = new ArrayList<>();
        if (source.selectedVariant == null && source.options.isEmpty()) return;
        if (!(product instanceof MenuItem)) {
            throw new IllegalStateException("Missing menu for line " + lineId);
        }
        MenuItem menu = (MenuItem) product;
        if (source.selectedVariant != null) {
            String id = source.selectedVariant.getVariantId();
            selectedVariant = menu.findVariant(id);
            if (selectedVariant == null) throw new IllegalStateException("Missing variant " + id);
        }
        for (SelectedOption selected : source.options) {
            String groupId = source.findOptionGroup(selected.getOption()).getGroupId();
            String optionId = selected.getOption().getOptionId();
            DrinkOption copy = null;
            for (OptionGroup group : menu.getOptionGroups()) {
                if (!group.getGroupId().equals(groupId)) continue;
                for (DrinkOption option : group.getOptions()) {
                    if (copy == null && option.getOptionId().equals(optionId)) copy = option;
                }
            }
            if (copy == null) throw new IllegalStateException("Missing option " + optionId);
            options.add(new SelectedOption(selected, copy));
        }
    }

    public void setQuantity(BigDecimal quantity) {

        if (!product.validateQuantity(quantity)) {
            throw new IllegalArgumentException(
                    "Invalid product quantity");
        }

        this.quantity = quantity;
    }

    public void selectVariant(DrinkVariant variant) {

        if (!(product instanceof MenuItem)) {
            throw new IllegalArgumentException(
                    "Only menu items support drink variants");
        }
        MenuItem menuItem = (MenuItem) product;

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

        boolean removed = false;
        for (int i = options.size() - 1; i >= 0; i--) {
            if (options.get(i).getOption().getOptionId().equals(optionId)) {
                options.remove(i);
                removed = true;
            }
        }

        if (!removed) {
            throw new IllegalArgumentException(
                    "Selected option not found");
        }

        refreshPriceSnapshot();
    }

    private OptionGroup findOptionGroup(DrinkOption option) {

        if (!(product instanceof MenuItem)) {
            throw new IllegalArgumentException(
                    "Product does not support options");
        }
        MenuItem menuItem = (MenuItem) product;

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

        if (product instanceof MenuItem) {
            MenuItem menuItem = (MenuItem) product;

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

    public int getLineId() {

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
