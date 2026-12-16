package product;

public class Category {
    private final String categoryId;
    private String name;
    private String description;
    private boolean active;

    public Category(String categoryId, String name, String description) {
        if (categoryId == null || categoryId.isBlank()) {
            throw new IllegalArgumentException("Category ID is required");
        }
        this.categoryId = categoryId;
        rename(name);
        this.description = description == null ? "" : description;
        this.active = true;
    }

    /** Uniqueness of the name is checked by ProductManager. */
    public void rename(String name) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("Category name must not be blank");
        }
        this.name = name.trim();
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    /** ProductManager must reject or move active products before calling this. */
    public void deactivate() {
        this.active = false;
    }

    public void activate() {
        this.active = true;
    }

    public String getCategoryId() { return categoryId; }
    public String getName() { return name; }
    public String getDescription() { return description; }
    public boolean isActive() { return active; }
}