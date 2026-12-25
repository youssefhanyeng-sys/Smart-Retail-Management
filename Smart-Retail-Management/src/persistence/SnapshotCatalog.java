package persistence;

import product.Category;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import product.UnitProduct;
import product.WeightedProduct;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** One instance per snapshot so menus sharing a variant or option still share its copy. */
final class SnapshotCatalog {
    private final Map<DrinkVariant, DrinkVariant> variants = new IdentityHashMap<>();
    private final Map<DrinkOption, DrinkOption> options = new IdentityHashMap<>();

    static Category copyCategory(Category source) {
        Category copy = new Category(source.getCategoryId(), source.getName(), source.getDescription());
        if (!source.isActive()) copy.deactivate();
        return copy;
    }

    Product copyProduct(Product source) {
        Product copy;
        if (source instanceof MenuItem) {
            MenuItem menu = (MenuItem) source;
            copy = copyMenu(menu);
        } else if (source instanceof WeightedProduct) {
            WeightedProduct weighted = (WeightedProduct) source;
            copy = new WeightedProduct(source.getProductId(), source.getSku(), source.getName(),
                    source.getDescription(), source.getCategoryId(), source.getBasePrice(),
                    source.getImagePath(), source.getStockId(), weighted.getSellingUnit());
        } else if (source.getClass() == UnitProduct.class) {
            copy = new UnitProduct(source.getProductId(), source.getSku(), source.getName(),
                    source.getDescription(), source.getCategoryId(), source.getBasePrice(),
                    source.getImagePath(), source.getStockId());
        } else {
            throw new UnsupportedOperationException("Unknown product type: " + source.getClass());
        }
        copy.setAvailability(source.isAvailable());
        if (!source.isActive()) copy.deactivate();
        return copy;
    }

    private MenuItem copyMenu(MenuItem source) {
        MenuItem copy = new MenuItem(source.getProductId(), source.getSku(), source.getName(),
                source.getDescription(), source.getCategoryId(), source.getBasePrice(),
                source.getImagePath(), source.getPreparationMinutes());
        for (DrinkVariant variant : source.getAllVariants()) {
            if (!variants.containsKey(variant)) {
                variants.put(variant, copyVariant(variant));
            }
            copy.addVariant(variants.get(variant));
        }
        for (OptionGroup group : source.getOptionGroups()) {
            List<DrinkOption> choices = new ArrayList<>();
            for (DrinkOption option : group.getOptions()) {
                if (!options.containsKey(option)) {
                    options.put(option, copyOption(option));
                }
                choices.add(options.get(option));
            }
            copy.addOptionGroup(new OptionGroup(group.getGroupId(), group.getGroupName(),
                    group.getMinSelections(), group.getMaxSelections(), group.isRequired(), choices));
        }
        return copy;
    }

    private static DrinkVariant copyVariant(DrinkVariant source) {
        DrinkVariant copy = new DrinkVariant(source.getVariantId(), source.getSizeName(),
                source.getPrice(), source.getRecipe());
        if (!source.isAvailable()) copy.deactivate();
        return copy;
    }

    private static DrinkOption copyOption(DrinkOption source) {
        DrinkOption copy = new DrinkOption(source.getOptionId(), source.getName(),
                source.getExtraPrice(), source.getMaxSelection(), source.getAdjustments());
        copy.setAvailable(source.isAvailable());
        return copy;
    }
}
