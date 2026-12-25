package order;

import inventory.InventoryManager;
import product.Category;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import product.ProductManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

public final class MenuService {
    // The inventory adapter checks feasibility without reserving or deducting stock.
    public interface StockCheck {
        boolean canSell(Product product);
        boolean canPrepare(MenuItem drink, DrinkVariant variant);
    }

    // The till reads the live catalog, or a fixed list when no catalog is given.
    private final ProductManager catalog;
    private final List<Category> fixedCategories;
    private final List<Product> fixedProducts;
    private final StockCheck stock;

    // Live catalog for the POS. Each request reads the current manager data.
    public MenuService(ProductManager catalog, InventoryManager inventory) {
        Objects.requireNonNull(inventory);
        this.catalog = catalog;
        this.fixedCategories = null;
        this.fixedProducts = null;
        this.stock = new StockCheck() {
            @Override
            public boolean canSell(Product product) {
                return inventory.canSell(product);
            }

            @Override
            public boolean canPrepare(MenuItem drink, DrinkVariant variant) {
                return inventory.canPrepare(drink, variant);
            }
        };
    }

    // Build a new snapshot when catalog entries are added or removed.
    public MenuService(List<Category> categories, List<? extends Product> products,
                       StockCheck stock) {
        this.catalog = null;
        this.fixedCategories = List.copyOf(categories);
        this.fixedProducts = List.copyOf(products);
        this.stock = Objects.requireNonNull(stock, "Stock check is required");
    }

    private List<Category> allCategories() {
        if (catalog != null) {
            return catalog.getCategories();
        }
        return fixedCategories;
    }

    private List<Product> allProducts() {
        if (catalog != null) {
            return catalog.getProducts();
        }
        return fixedProducts;
    }

    public List<Category> getAvailableCategories() {
        List<Category> result = new ArrayList<>();
        for (Category category : allCategories()) {
            if (category.isActive() && hasSellableProduct(category)) {
                result.add(category);
            }
        }
        return Collections.unmodifiableList(result);
    }

    private boolean hasSellableProduct(Category category) {
        for (Product product : allProducts()) {
            if (product.isSellable() && product.getCategoryId().equals(category.getCategoryId())) {
                return true;
            }
        }
        return false;
    }

    // The catalog can still show a sold-out product with an availability label.
    public List<Product> getAvailableProducts() {
        List<Product> result = new ArrayList<>();
        for (Product product : allProducts()) {
            if (product.isSellable() && hasActiveCategory(product)) {
                result.add(product);
            }
        }
        return Collections.unmodifiableList(result);
    }

    private boolean hasActiveCategory(Product product) {
        for (Category category : allCategories()) {
            if (category.isActive() && category.getCategoryId().equals(product.getCategoryId())) {
                return true;
            }
        }
        return false;
    }

    public List<Product> getProductsByCategory(String categoryId) {
        List<Product> result = new ArrayList<>();
        for (Product product : getAvailableProducts()) {
            if (product.getCategoryId().equals(categoryId)) {
                result.add(product);
            }
        }
        return Collections.unmodifiableList(result);
    }

    private Product findVisibleProduct(String productId) {
        for (Product product : getAvailableProducts()) {
            if (product.getProductId().equals(productId)) {
                return product;
            }
        }
        return null;
    }

    public List<OptionGroup> getProductOptions(String productId) {
        Product product = findVisibleProduct(productId);
        if (product instanceof MenuItem) {
            MenuItem drink = (MenuItem) product;
            return List.copyOf(drink.getOptionGroups());
        }
        return List.of();
    }

    public boolean isProductAvailable(String productId) {
        Product product = findVisibleProduct(productId);
        if (product == null) {
            return false;
        }
        if (product instanceof MenuItem) {
            MenuItem drink = (MenuItem) product;
            for (DrinkVariant variant : drink.getAvailableVariants()) {
                if (stock.canPrepare(drink, variant)) {
                    return true;
                }
            }
            return false;
        }
        return stock.canSell(product);
    }

    public List<Product> searchMenu(String keyword) {
        String query = Objects.requireNonNull(keyword, "Keyword is required")
                .strip().toLowerCase(Locale.ROOT);
        List<Product> result = new ArrayList<>();
        for (Product product : getAvailableProducts()) {
            if (product.getName().toLowerCase(Locale.ROOT).contains(query)
                        || product.getSku().toLowerCase(Locale.ROOT).contains(query)) {
                result.add(product);
            }
        }
        return Collections.unmodifiableList(result);
    }
}
