package product;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import authentication_and_security.PermissionCheck;
import inventory.MeasurementUnit;
import util.IdGenerator;

import java.math.BigDecimal;
import java.util.*;

/** A catalog for one in-memory state. The caller supplies the current permission check. */
public final class ProductManager {
    private final Map<String, Category> categories = new LinkedHashMap<>();
    private final Map<String, Product> products = new LinkedHashMap<>();
    private final PermissionCheck allowed;

    public ProductManager(PermissionCheck allowed) {
        this.allowed = Objects.requireNonNull(allowed);
    }

    private void require(Employee actor, Permission permission) {
        if (actor == null || !allowed.isAllowed(actor, permission)) {
            throw new SecurityException("Missing permission: " + permission);
        }
    }

    public Category createCategory(Employee actor, IdGenerator ids, String name, String description) {
        require(actor, Permission.MANAGE_PRODUCTS);
        Category category = new Category(Integer.toString(ids.nextId(IdGenerator.Category.PRODUCT_CATEGORY)),
                name, description);
        addCategory(actor, category);
        return category;
    }

    public UnitProduct createUnitProduct(
            Employee actor, IdGenerator ids, String sku, String name, String description,
            String categoryId, BigDecimal basePrice, String imagePath, String stockId) {
        require(actor, Permission.MANAGE_PRODUCTS);
        UnitProduct product = new UnitProduct(Integer.toString(ids.nextId(IdGenerator.Category.PRODUCT)),
                sku, name, description, categoryId, basePrice, imagePath, stockId);
        addProduct(actor, product);
        return product;
    }

    public WeightedProduct createWeightedProduct(
            Employee actor, IdGenerator ids, String sku, String name, String description,
            String categoryId, BigDecimal basePrice, String imagePath, String stockId,
            MeasurementUnit sellingUnit) {
        require(actor, Permission.MANAGE_PRODUCTS);
        WeightedProduct product = new WeightedProduct(Integer.toString(ids.nextId(IdGenerator.Category.PRODUCT)),
                sku, name, description, categoryId, basePrice, imagePath, stockId, sellingUnit);
        addProduct(actor, product);
        return product;
    }

    public MenuItem createMenuItem(
            Employee actor, IdGenerator ids, String sku, String name, String description,
            String categoryId, BigDecimal basePrice, String imagePath, int preparationMinutes,
            List<DrinkVariant> variants, List<OptionGroup> optionGroups) {
        require(actor, Permission.MANAGE_PRODUCTS);
        require(actor, Permission.MANAGE_RECIPES);
        MenuItem product = new MenuItem(Integer.toString(ids.nextId(IdGenerator.Category.PRODUCT)),
                sku, name, description, categoryId, basePrice, imagePath, preparationMinutes);
        for (DrinkVariant drinkVariant : variants) {
            product.addVariant(drinkVariant);
        }
        for (OptionGroup optionGroup : optionGroups) {
            product.addOptionGroup(optionGroup);
        }
        addProduct(actor, product);
        return product;
    }

    public void addCategory(Employee actor, Category category) {
        saveCategory(actor, category, false);
    }

    public void updateCategory(Employee actor, Category category) {
        saveCategory(actor, category, true);
    }

    private void saveCategory(Employee actor, Category category, boolean update) {
        require(actor, Permission.MANAGE_PRODUCTS);
        String id = category.getCategoryId();
        if (categories.containsKey(id) != update) {
            throw new IllegalArgumentException("Duplicate or unknown category: " + id);
        }
        for (Category current : categories.values()) {
            if (!current.getCategoryId().equals(id)
                    && current.getName().equalsIgnoreCase(category.getName())) {
                throw new IllegalArgumentException("Duplicate category name");
            }
        }
        if (!category.isActive()) {
            for (Product product : getProductsByCategory(id)) {
                if (product.isActive()) {
                    throw new IllegalStateException("Move or deactivate active products first");
                }
            }
        }
        categories.put(id, category);
    }

    public void addProduct(Employee actor, Product product) {
        saveProduct(actor, product, false);
    }

    public void updateProduct(Employee actor, Product product) {
        saveProduct(actor, product, true);
    }

    private void saveProduct(Employee actor, Product product, boolean update) {
        require(actor, Permission.MANAGE_PRODUCTS);
        String id = product.getProductId();
        Product previous = products.get(id);
        if ((previous != null) != update) {
            throw new IllegalArgumentException("Duplicate or unknown product: " + id);
        }
        if (product instanceof MenuItem || previous instanceof MenuItem) {
            require(actor, Permission.MANAGE_RECIPES);
        }
        Category category = categories.get(product.getCategoryId());
        if (category == null || !category.isActive()) {
            throw new IllegalArgumentException("An active category is required");
        }
        for (Product current : products.values()) {
            if (!current.getProductId().equals(id)
                    && current.getSku().equalsIgnoreCase(product.getSku())) {
                throw new IllegalArgumentException("Duplicate SKU");
            }
        }
        if (product instanceof MenuItem) {
            MenuItem drink = (MenuItem) product;
            Set<String> optionIds = new HashSet<>();
            for (OptionGroup group : drink.getOptionGroups()) {
                for (DrinkOption option : group.getOptions()) {
                    if (!optionIds.add(option.getOptionId())) {
                        throw new IllegalArgumentException("Ambiguous option ID");
                    }
                }
            }
        } else if (product.getStockId() == null || product.getStockId().isBlank()) {
            throw new IllegalArgumentException("Retail product requires linked stock");
        }
        products.put(id, product);
    }

    public Product findProduct(String id) {
        Product product = products.get(id);
        if (product == null) throw new IllegalArgumentException("Unknown product: " + id);
        return product;
    }

    public void removeProduct(Employee actor, String id) {
        require(actor, Permission.MANAGE_PRODUCTS);
        findProduct(id).deactivate();
    }

    public void changePrice(Employee actor, String id, BigDecimal price) {
        require(actor, Permission.MANAGE_PRODUCTS);
        findProduct(id).setPrice(price);
    }

    public void setAvailability(Employee actor, String id, boolean available) {
        require(actor, Permission.MANAGE_PRODUCTS);
        findProduct(id).setAvailability(available);
    }

    public List<Category> getCategories() {
        return List.copyOf(categories.values());
    }

    public List<Product> getProducts() {
        return List.copyOf(products.values());
    }

    public List<Product> getProductsByCategory(String id) {
        List<Product> result = new ArrayList<>();
        for (Product product : products.values()) {
            if (product.getCategoryId().equals(id)) {
                result.add(product);
            }
        }
        return Collections.unmodifiableList(result);
    }

    public List<Product> searchProducts(String keyword) {
        String query = keyword.strip().toLowerCase(Locale.ROOT);
        List<Product> result = new ArrayList<>();
        for (Product product : products.values()) {
            if (product.getName().toLowerCase(Locale.ROOT).contains(query)
                        || product.getSku().toLowerCase(Locale.ROOT).contains(query)) {
                result.add(product);
            }
        }
        return Collections.unmodifiableList(result);
    }
}
