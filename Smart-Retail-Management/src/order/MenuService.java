package order;

import inventory.InventoryManager;
import product.ProductManager;
import product.Category;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

public final class MenuService {
    // The inventory adapter checks feasibility without reserving or deducting stock.
    public interface StockCheck {
        boolean canSell(Product product);
        boolean canPrepare(MenuItem drink, DrinkVariant variant);
    }

    private final Supplier<List<Category>> categories;
    private final Supplier<List<Product>> products;
    private final StockCheck stock;

    // Live catalog for the POS. Each request reads the current manager data.
    public MenuService(ProductManager catalog, InventoryManager inventory) {
        Objects.requireNonNull(inventory);
        this.categories = catalog::getCategories;
        this.products = catalog::getProducts;
        this.stock = new StockCheck() {
            public boolean canSell(Product product) {
                return inventory.canSell(product);
            }

            public boolean canPrepare(MenuItem drink, DrinkVariant variant) {
                return inventory.canPrepare(drink, variant);
            }
        };
    }

    // Build a new snapshot when catalog entries are added or removed.
    public MenuService(List<Category> categories, List<? extends Product> products,
                       StockCheck stock) {
        List<Category> categorySnapshot = List.copyOf(categories);
        this.categories = () -> categorySnapshot;
        List<Product> productSnapshot = List.copyOf(products);
        this.products = () -> productSnapshot;
        this.stock = Objects.requireNonNull(stock, "Stock check is required");
    }

    public List<Category> getAvailableCategories() {
        List<Product> current = products.get();
        return categories.get().stream()
                .filter(Category::isActive)
                .filter(category -> current.stream().anyMatch(product ->
                        product.isSellable()
                        && product.getCategoryId().equals(category.getCategoryId())))
                .toList();
    }

    // The catalog can still show a sold-out product with an availability label.
    public List<Product> getAvailableProducts() {
        List<Category> current = categories.get();
        return products.get().stream()
                .filter(Product::isSellable)
                .filter(product -> current.stream().anyMatch(category ->
                        category.isActive()
                        && category.getCategoryId().equals(product.getCategoryId())))
                .toList();
    }

    public List<Product> getProductsByCategory(String categoryId) {
        return getAvailableProducts().stream()
                .filter(product -> product.getCategoryId().equals(categoryId))
                .toList();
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
        if (product instanceof MenuItem drink) {
            return List.copyOf(drink.getOptionGroups());
        }
        return List.of();
    }

    public boolean isProductAvailable(String productId) {
        Product product = findVisibleProduct(productId);
        if (product == null) {
            return false;
        }
        if (product instanceof MenuItem drink) {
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
        return getAvailableProducts().stream()
                .filter(product -> product.getName().toLowerCase(Locale.ROOT).contains(query)
                        || product.getSku().toLowerCase(Locale.ROOT).contains(query))
                .toList();
    }
}
