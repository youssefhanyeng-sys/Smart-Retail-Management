package product;

import java.math.BigDecimal;

public abstract class Product {
    private final String productId;
    private String sku;
    private String name;
    private String description;
    private String categoryId;
    private BigDecimal basePrice;
    private String imagePath;
    private String stockId;      // linked stock item (retail goods), may be null
    private boolean active;
    private boolean available;

    protected Product(String productId, String sku, String name, String description,
                      String categoryId, BigDecimal basePrice,
                      String imagePath, String stockId) {
        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("Product ID is required");
        }
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("SKU is required");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        if (categoryId == null || categoryId.isBlank()) {
            throw new IllegalArgumentException("Category ID is required");
        }
        this.productId = productId;
        this.sku = sku.trim();
        this.name = name.trim();
        this.description = description == null ? "" : description;
        this.categoryId = categoryId;
        this.imagePath = imagePath;
        this.stockId = stockId;
        this.active = true;
        this.available = true;
        setPrice(basePrice);
    }

    public String getProductId() { return productId; }
    public String getSku() { return sku; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public String getCategoryId() { return categoryId; }
    public BigDecimal getBasePrice() { return basePrice; }
    public String getImagePath() { return imagePath; }
    public String getStockId() { return stockId; }
    public boolean isActive() { return active; }
    public boolean isAvailable() { return available; }

    /** Product can be sold only when active and available. */
    public boolean isSellable() { return active && available; }

    /** Affects future sales only; historical sale lines keep their snapshot price. */
    public void setPrice(BigDecimal price) {
        if (price == null || price.signum() < 0) {
            throw new IllegalArgumentException("Price must not be null or negative");
        }
        this.basePrice = price;
    }

    public void setAvailability(boolean available) {
        this.available = available;
    }

    public void setName(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Product name is required");
        }
        this.name = name.trim();
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    public void setCategoryId(String categoryId) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new IllegalArgumentException("Category ID is required");
        }
        this.categoryId = categoryId;
    }

    public void setImagePath(String imagePath) { this.imagePath = imagePath; }

    /** Hide a discontinued item; ID and history are kept. */
    public void deactivate() {
        this.active = false;
    }

    public abstract boolean validateQuantity(BigDecimal quantity);

    public abstract BigDecimal calculatePrice(BigDecimal quantity);
}