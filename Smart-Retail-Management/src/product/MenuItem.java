package product;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class MenuItem extends UnitProduct {
    private int preparationMinutes;
    private final List<DrinkVariant> variants = new ArrayList<>();
    private final List<OptionGroup> optionGroups = new ArrayList<>();

    public MenuItem(String productId, String sku, String name, String description,
                    String categoryId, BigDecimal basePrice, String imagePath,
                    int preparationMinutes) {
        super(productId, sku, name, description, categoryId, basePrice, imagePath, null);
        if (preparationMinutes < 0) {
            throw new IllegalArgumentException("Preparation time must not be negative");
        }
        this.preparationMinutes = preparationMinutes;
    }

    public int getPreparationMinutes() { return preparationMinutes; }

    public void addVariant(DrinkVariant variant) {
        if (variant == null) {
            throw new IllegalArgumentException("Variant is required");
        }
        if (findVariant(variant.getVariantId()) != null) {
            throw new IllegalArgumentException("Duplicate variant ID: " + variant.getVariantId());
        }
        variants.add(variant);
    }

    /** Deactivates only; history keeps pointing to the variant. */
    public void removeVariant(String id) {
        DrinkVariant v = findVariant(id);
        if (v == null) {
            throw new IllegalArgumentException("Variant not found: " + id);
        }
        v.deactivate();
    }

    public void addOptionGroup(OptionGroup group) {
        if (group == null) {
            throw new IllegalArgumentException("Option group is required");
        }
        for (OptionGroup g : optionGroups) {
            if (g.getGroupId().equals(group.getGroupId())) {
                throw new IllegalArgumentException("Duplicate group ID: " + group.getGroupId());
            }
        }
        optionGroups.add(group);
    }

    /** Includes retired variants still referenced by historical orders. */
    public List<DrinkVariant> getAllVariants() {
        return List.copyOf(variants);
    }

    public List<DrinkVariant> getAvailableVariants() {
        List<DrinkVariant> result = new ArrayList<>();
        for (DrinkVariant v : variants) {
            if (v.isAvailable()) result.add(v);
        }
        return Collections.unmodifiableList(result);
    }

    public List<OptionGroup> getOptionGroups() {
        return Collections.unmodifiableList(optionGroups);
    }

    /** Finds a variant (active or not), or null. */
    public DrinkVariant findVariant(String id) {
        for (DrinkVariant v : variants) {
            if (v.getVariantId().equals(id)) return v;
        }
        return null;
    }

    /** A menu item is sellable only with at least one available variant. */
    @Override
    public boolean isSellable() {
        return super.isSellable() && !getAvailableVariants().isEmpty();
    }
}
