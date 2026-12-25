package store;

import Setup.CoffeeShop;
import authentication_and_security.Employee;
import authentication_and_security.Password;
import authentication_and_security.StaffAdministration.Role;
import authentication_and_security.StaffAdministration;
import discount.DiscountPolicy;
import inventory.MeasurementUnit;
import inventory.MovementType;
import inventory.StockBatch;
import inventory.StockItem;
import persistence.AppState;
import persistence.StateCoordinator;
import product.Category;
import product.DrinkVariant;
import product.MenuItem;
import product.Product;
import product.Recipe;
import product.RecipeItem;
import product.UnitProduct;
import supplier.Supplier;
import transaction.Transaction;
import transaction.purchase.Purchase;
import transaction.purchase.PurchaseItem;
import util.IdGenerator;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static authentication_and_security.Permission.*;

/**
 * The owner's and manager's side of the live store: staff accounts, categories, stock items,
 * deliveries, menu items and shop details. Like {@link LiveStore}, every change checks the
 * signed-in account in the saved data and is written in one save, or not at all.
 */
public final class BackOffice {
    /** Suggested on a new store so the first menu items have somewhere to go. */
    public static final List<String> STARTER_CATEGORIES =
            List.of("Hot drinks", "Cold drinks", "Pastries", "Packaged goods");

    public static class StaffMember {
        private final String id;
        private final String fullName;
        private final String username;
        private final Role role;
        private final String phone;
        private final String email;
        private final boolean active;

        public StaffMember(String id, String fullName, String username, Role role, String phone,
                String email, boolean active) {
            this.id = id;
            this.fullName = fullName;
            this.username = username;
            this.role = role;
            this.phone = phone;
            this.email = email;
            this.active = active;
        }

        public String getId() {
            return id;
        }

        public String getFullName() {
            return fullName;
        }

        public String getUsername() {
            return username;
        }

        public Role getRole() {
            return role;
        }

        public String getPhone() {
            return phone;
        }

        public String getEmail() {
            return email;
        }

        public boolean isActive() {
            return active;
        }

        @Override
        public String toString() {
            return fullName + " (" + role.label() + (active ? "" : ", inactive") + ")";
        }
    }

    public static class CategoryView {
        private final String id;
        private final String name;
        private final int products;

        public CategoryView(String id, String name, int products) {
            this.id = id;
            this.name = name;
            this.products = products;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public int getProducts() {
            return products;
        }

        @Override
        public String toString() { return name; }
    }

    public static class StockView {
        private final String id;
        private final String name;
        private final MeasurementUnit unit;
        private final BigDecimal onHand;
        private final BigDecimal reorderLevel;
        private final BigDecimal targetLevel;
        private final boolean perishable;

        public StockView(String id, String name, MeasurementUnit unit, BigDecimal onHand,
                BigDecimal reorderLevel, BigDecimal targetLevel, boolean perishable) {
            this.id = id;
            this.name = name;
            this.unit = unit;
            this.onHand = onHand;
            this.reorderLevel = reorderLevel;
            this.targetLevel = targetLevel;
            this.perishable = perishable;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public MeasurementUnit getUnit() {
            return unit;
        }

        public BigDecimal getOnHand() {
            return onHand;
        }

        public BigDecimal getReorderLevel() {
            return reorderLevel;
        }

        public BigDecimal getTargetLevel() {
            return targetLevel;
        }

        public boolean isPerishable() {
            return perishable;
        }

        public boolean low() { return onHand.compareTo(reorderLevel) <= 0; }

        @Override
        public String toString() { return name + " (" + unitLabel(unit) + ")"; }
    }

    public static class SizeView {
        private final String name;
        private final BigDecimal price;

        public SizeView(String name, BigDecimal price) {
            this.name = name;
            this.price = price;
        }

        public String getName() {
            return name;
        }

        public BigDecimal getPrice() {
            return price;
        }
    }

    public static class ProductView {
        private final String id;
        private final String sku;
        private final String name;
        private final String category;
        private final boolean drink;
        private final BigDecimal price;
        private final List<SizeView> sizes;
        private final String stockName;
        private final boolean available;
        private final boolean active;

        public ProductView(String id, String sku, String name, String category, boolean drink,
                BigDecimal price, List<SizeView> sizes, String stockName, boolean available,
                boolean active) {
            this.id = id;
            this.sku = sku;
            this.name = name;
            this.category = category;
            this.drink = drink;
            this.price = price;
            this.sizes = List.copyOf(sizes);
            this.stockName = stockName;
            this.available = available;
            this.active = active;
        }

        public String getId() {
            return id;
        }

        public String getSku() {
            return sku;
        }

        public String getName() {
            return name;
        }

        public String getCategory() {
            return category;
        }

        public boolean isDrink() {
            return drink;
        }

        public BigDecimal getPrice() {
            return price;
        }

        public List<SizeView> getSizes() {
            return sizes;
        }

        public String getStockName() {
            return stockName;
        }

        public boolean isAvailable() {
            return available;
        }

        public boolean isActive() {
            return active;
        }

        @Override
        public String toString() { return name; }
    }

    /** Amount of one stock item, in its base unit (grams, millilitres or pieces). */
    public static class Ingredient {
        private final String stockId;
        private final BigDecimal quantity;

        public Ingredient(String stockId, BigDecimal quantity) {
            this.stockId = stockId;
            this.quantity = quantity;
        }

        public String getStockId() {
            return stockId;
        }

        public BigDecimal getQuantity() {
            return quantity;
        }
    }

    public static class Size {
        private final String name;
        private final BigDecimal price;
        private final List<Ingredient> recipe;

        public Size(String name, BigDecimal price, List<Ingredient> recipe) {
            this.name = name;
            this.price = price;
            this.recipe = List.copyOf(recipe);
        }

        public String getName() {
            return name;
        }

        public BigDecimal getPrice() {
            return price;
        }

        public List<Ingredient> getRecipe() {
            return recipe;
        }
    }

    public static class ShopDetails {
        private final String name;
        private final String address;
        private final String phone;
        private final String email;

        public ShopDetails(String name, String address, String phone, String email) {
            this.name = name;
            this.address = address;
            this.phone = phone;
            this.email = email;
        }

        public String getName() {
            return name;
        }

        public String getAddress() {
            return address;
        }

        public String getPhone() {
            return phone;
        }

        public String getEmail() {
            return email;
        }
    }

    private final StateCoordinator state;
    private final Clock clock;

    BackOffice(StateCoordinator state, Clock clock) {
        this.state = Objects.requireNonNull(state);
        this.clock = Objects.requireNonNull(clock);
    }

    // ================= STAFF =================

    public List<StaffMember> staff(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_EMPLOYEES);
        List<Employee> sorted = new ArrayList<>(data.getEmployees());
        sorted.sort(new Comparator<Employee>() {
            @Override
            public int compare(Employee first, Employee second) {
                if (first.isActive() != second.isActive()) {
                    return first.isActive() ? -1 : 1;
                }
                int result = Integer.compare(Role.of(first).ordinal(), Role.of(second).ordinal());
                if (result != 0) {
                    return result;
                }
                return first.getFullName().compareToIgnoreCase(second.getFullName());
            }
        });
        List<StaffMember> result = new ArrayList<>();
        for (Employee employee : sorted) {
            result.add(BackOffice.view(employee));
        }
        return Collections.unmodifiableList(result);
    }

    /** Owners add any role. Managers add cashiers and baristas. */
    public StaffMember addStaff(StaffSession session, Role role, String fullName, String phone, String email,
                                String username, char[] password) throws IOException {
        char[] secret = password == null ? null : password.clone();
        try {
            if (username != null && !username.isBlank() && !username.strip().matches("[A-Za-z0-9._-]{3,30}"))
                throw new IllegalArgumentException(
                        "Username: use 3 to 30 letters, digits, dots, dashes or underscores.");
            synchronized (state) {
                AppState data = state.startChange();
                Employee actor = LiveStore.resolve(data, session, MANAGE_EMPLOYEES);
                for (Employee existing : data.getEmployees())
                    if (username != null && existing.getUsername().equalsIgnoreCase(username.strip()))
                        throw new IllegalArgumentException("Username: \"" + username.strip() + "\" is taken.");
                StaffMember result = view(StaffAdministration.add(data, actor, role, fullName, phone, email,
                        username == null ? null : username.strip(), secret, LocalDate.now(clock)));
                state.saveChange(data);
                return result;
            }
        } finally {
            Password.clear(secret);
            Password.clear(password);
        }
    }

    public void updateContact(StaffSession session, String id, String fullName, String phone, String email)
            throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            StaffAdministration.updateContact(data, LiveStore.resolve(data, session, MANAGE_EMPLOYEES), id,
                    fullName, phone, email);
            state.saveChange(data);
        }
    }

    public void resetPassword(StaffSession session, String id, char[] password) throws IOException {
        char[] secret = password == null ? null : password.clone();
        try {
            synchronized (state) {
                AppState data = state.startChange();
                StaffAdministration.resetPassword(data, LiveStore.resolve(data, session, MANAGE_EMPLOYEES), id,
                        secret);
                state.saveChange(data);
            }
        } finally {
            Password.clear(secret);
            Password.clear(password);
        }
    }

    public void deactivate(StaffSession session, String id) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            StaffAdministration.deactivate(data, LiveStore.resolve(data, session, MANAGE_EMPLOYEES), id);
            state.saveChange(data);
        }
    }

    private static StaffMember view(Employee employee) {
        return new StaffMember(employee.getEmployeeId(), employee.getFullName(), employee.getUsername(),
                Role.of(employee), employee.getPhone(), employee.getEmail(), employee.isActive());
    }

    // ================= SHOP DETAILS =================

    public ShopDetails shopDetails(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session);
        CoffeeShop shop = data.getCoffeeShop();
        if (shop == null || shop.getBusinessId() == null) return new ShopDetails("", "", "", "");
        return new ShopDetails(shop.getName(), shop.getAddress(), shop.getPhone(), shop.getEmail());
    }

    /** The name, address and contact details printed on receipts. Owners only. */
    public void saveShopDetails(StaffSession session, ShopDetails details) throws IOException {
        Objects.requireNonNull(details);
        require(details.getName(), "Shop name");
        require(details.getAddress(), "Address");
        if (details.getPhone() == null || !details.getPhone().strip().matches("[+0-9 ()-]*[0-9][0-9 ()-]*"))
            throw new IllegalArgumentException("Phone: use digits, spaces, +, - or brackets.");
        if (details.getEmail() == null || !details.getEmail().strip().matches("[^ @]+@[^ @]+[.][^ @]+"))
            throw new IllegalArgumentException("Email: enter an address such as hello@example.com.");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_BUSINESS);
            CoffeeShop current = data.getCoffeeShop();
            if (current == null || current.getSettings() == null)
                throw new IllegalStateException("Finish the store setup first.");
            String id = current.getBusinessId() == null ? "1" : current.getBusinessId();
            data.setCoffeeShop(new CoffeeShop(id, details.getName().strip(), details.getAddress().strip(),
                    details.getPhone().strip(), details.getEmail().strip(),
                    current.getLogoPath() == null ? "" : current.getLogoPath(), current.getSettings()));
            state.saveChange(data);
        }
    }

    // ================= CATEGORIES =================

    public List<CategoryView> categories(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_PRODUCTS, MANAGE_INVENTORY);
        Map<String, Integer> counts = new HashMap<>();
        for (Product product : data.getProducts()) {
            if (product.isActive()) {
                counts.put(product.getCategoryId(), counts.getOrDefault(product.getCategoryId(), 0) + 1);
            }
        }
        List<CategoryView> result = new ArrayList<>();
        for (Category category : data.getCategories()) {
            if (category.isActive()) {
                result.add(new CategoryView(category.getCategoryId(), category.getName(),
                        counts.getOrDefault(category.getCategoryId(), 0)));
            }
        }
        return Collections.unmodifiableList(result);
    }

    public CategoryView addCategory(StaffSession session, String name) throws IOException {
        String clean = require(name, "Category name");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            CategoryView result = new CategoryView(newCategory(data, clean), clean, 0);
            state.saveChange(data);
            return result;
        }
    }

    /** Renames an existing active category. Duplicate names are rejected. */
    public void renameCategory(StaffSession session, String categoryId, String newName) throws IOException {
        String clean = require(newName, "Category name");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Category target = null;
            for (Category category : data.getCategories()) {
                if (category.getCategoryId().equals(categoryId) && category.isActive()) {
                    target = category;
                    break;
                }
            }
            if (target == null) {
                throw new IllegalArgumentException("Choose a category first.");
            }
            for (Category other : data.getCategories()) {
                if (other != target && other.isActive() && other.getName().equalsIgnoreCase(clean)) {
                    throw new IllegalArgumentException("Category name: \"" + clean + "\" already exists.");
                }
            }
            target.rename(clean);
            state.saveChange(data);
        }
    }

    /** Adds the starter categories the store does not have yet. Returns the names added. */
    public List<String> addStarterCategories(StaffSession session) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Set<String> existing = new HashSet<>();
            for (Category category : data.getCategories()) {
                existing.add(category.getName().toLowerCase(Locale.ROOT));
            }
            List<String> added = new ArrayList<>();
            for (String name : STARTER_CATEGORIES) {
                if (existing.contains(name.toLowerCase(Locale.ROOT))) continue;
                newCategory(data, name);
                added.add(name);
            }
            List<String> result = List.copyOf(added);
            state.saveChange(data);
            return result;
        }
    }

    private static String newCategory(AppState data, String name) {
        for (Category category : data.getCategories())
            if (category.getName().equalsIgnoreCase(name))
                throw new IllegalArgumentException("Category name: \"" + name + "\" already exists.");
        List<String> usedIds = new ArrayList<>();
        for (Category category : data.getCategories()) usedIds.add(category.getCategoryId());
        String id = freeId("C", usedIds);
        data.addCategory(new Category(id, name, ""));
        return id;
    }

    // ================= STOCK =================

    public List<StockView> stock(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_INVENTORY, MANAGE_PRODUCTS, RECORD_PURCHASE);
        LocalDate today = LocalDate.now(clock);
        Map<String, BigDecimal> onHand = new java.util.HashMap<>();
        for (StockBatch batch : data.getBatches())
            if (!batch.isExpired(today))
                onHand.put(batch.getStockId(),
                        onHand.getOrDefault(batch.getStockId(), BigDecimal.ZERO).add(batch.getRemainingQuantity()));
        List<StockItem> sorted = new ArrayList<>(data.getStockItems());
        sorted.sort(new Comparator<StockItem>() {
            @Override
            public int compare(StockItem first, StockItem second) {
                return first.getName().compareToIgnoreCase(second.getName());
            }
        });
        List<StockView> result = new ArrayList<>();
        for (StockItem stockItem : sorted) {
            result.add(new StockView(stockItem.getStockId(), stockItem.getName(), stockItem.getBaseUnit(),
                    onHand.getOrDefault(stockItem.getStockId(), BigDecimal.ZERO).stripTrailingZeros(),
                    stockItem.getReorderLevel(), stockItem.getTargetLevel(), stockItem.isPerishable()));
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Adds something the shop keeps in stock. Quantities are in the base unit: grams for
     * weight, millilitres for liquids, pieces for counted items.
     */
    public StockView addStockItem(StaffSession session, String name, MeasurementUnit unit, BigDecimal reorderLevel,
                                  BigDecimal targetLevel, boolean perishable) throws IOException {
        String clean = require(name, "Stock item name");
        if (unit != MeasurementUnit.GRAM && unit != MeasurementUnit.MILLILITER && unit != MeasurementUnit.PIECE)
            throw new IllegalArgumentException("Unit: choose grams, millilitres or pieces.");
        if (reorderLevel == null || reorderLevel.signum() < 0)
            throw new IllegalArgumentException("Reorder level: enter 0 or more.");
        if (targetLevel == null || targetLevel.compareTo(reorderLevel) < 0)
            throw new IllegalArgumentException("Target level: enter at least the reorder level.");
        if (unit == MeasurementUnit.PIECE && (fractional(reorderLevel) || fractional(targetLevel)))
            throw new IllegalArgumentException("Levels for pieces must be whole numbers.");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_INVENTORY);
            for (StockItem item : data.getStockItems())
                if (item.getName().equalsIgnoreCase(clean))
                    throw new IllegalArgumentException("Stock item name: \"" + clean + "\" already exists.");
            List<String> usedIds = new ArrayList<>();
            for (StockItem item : data.getStockItems()) usedIds.add(item.getStockId());
            String id = freeId("S", usedIds);
            data.addStockItem(new StockItem(id, clean, unit, reorderLevel, targetLevel, perishable));
            StockView result = new StockView(id, clean, unit, BigDecimal.ZERO, reorderLevel, targetLevel, perishable);
            state.saveChange(data);
            return result;
        }
    }

    /** Updates an existing stock item's name and reorder/target thresholds. */
    public void updateStockItem(StaffSession session, String stockId, String name, BigDecimal reorderLevel,
                                BigDecimal targetLevel) throws IOException {
        String clean = require(name, "Stock item name");
        if (reorderLevel == null || reorderLevel.signum() < 0)
            throw new IllegalArgumentException("Reorder level: enter 0 or more.");
        if (targetLevel == null || targetLevel.compareTo(reorderLevel) < 0)
            throw new IllegalArgumentException("Target level: enter at least the reorder level.");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_INVENTORY);
            StockItem item = null;
            for (StockItem stockItem : data.getStockItems()) {
                if (stockItem.getStockId().equals(stockId)) {
                    item = stockItem;
                    break;
                }
            }
            if (item == null) {
                throw new IllegalArgumentException("Choose a stock item first.");
            }
            if (item.getBaseUnit() == MeasurementUnit.PIECE && (fractional(reorderLevel) || fractional(targetLevel)))
                throw new IllegalArgumentException("Levels for pieces must be whole numbers.");
            for (StockItem other : data.getStockItems()) {
                if (other != item && other.getName().equalsIgnoreCase(clean)) {
                    throw new IllegalArgumentException("Stock item name: \"" + clean + "\" already exists.");
                }
            }
            item.setName(clean);
            if (targetLevel.compareTo(item.getReorderLevel()) < 0) {
                item.updateReorderLevel(reorderLevel);
                item.updateTargetLevel(targetLevel);
            } else {
                item.updateTargetLevel(targetLevel);
                item.updateReorderLevel(reorderLevel);
            }
            state.saveChange(data);
        }
    }

    /**
     * Records a one-item delivery from a supplier, paid in full. Quantity is in the item's
     * base unit and unit cost is the price of one base unit (for example one gram).
     * Perishable items need an expiry date.
     */
    public void receiveStock(StaffSession session, String supplierId, String invoiceNumber, String stockId,
                             BigDecimal quantity, BigDecimal unitCost, LocalDate expiry) throws IOException {
        if (quantity == null || quantity.signum() <= 0)
            throw new IllegalArgumentException("Quantity: enter more than 0.");
        if (unitCost == null || unitCost.signum() < 0)
            throw new IllegalArgumentException("Unit cost: enter 0 or more.");
        receiveDelivery(session, supplierId, invoiceNumber,
                List.of(new DeliveryLine(stockId, quantity, unitCost, expiry)), null, "");
    }

    /** One line of a supplier delivery, in the stock item's base unit. */
    public static class DeliveryLine {
        private final String stockId;
        private final BigDecimal quantity;
        private final BigDecimal unitCost;
        private final LocalDate expiry;

        public DeliveryLine(String stockId, BigDecimal quantity, BigDecimal unitCost, LocalDate expiry) {
            this.stockId = stockId;
            this.quantity = quantity;
            this.unitCost = unitCost;
            this.expiry = expiry;
        }

        public String getStockId() {
            return stockId;
        }

        public BigDecimal getQuantity() {
            return quantity;
        }

        public BigDecimal getUnitCost() {
            return unitCost;
        }

        public LocalDate getExpiry() {
            return expiry;
        }
    }

    /**
     * Records a supplier delivery through Moaz's PurchaseService: one purchase transaction,
     * one new lot and one PURCHASE movement per line. {@code amountPaid} null means paid in full.
     */
    public int receiveDelivery(StaffSession session, String supplierId, String invoiceNumber,
                               List<DeliveryLine> lines, BigDecimal amountPaid, String paymentReference)
            throws IOException {
        if (supplierId == null || supplierId.isBlank()) throw new IllegalArgumentException("Supplier: choose one.");
        String invoice = require(invoiceNumber, "Invoice number");
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Add at least one item.");
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, RECORD_PURCHASE);
            Workspace work = new Workspace(data, actor, clock);
            LocalDate today = LocalDate.now(clock);
            List<PurchaseItem> items = new ArrayList<>();
            for (DeliveryLine line : lines) {
                StockItem item = null;
                for (StockItem stockItem : data.getStockItems()) {
                    if (stockItem.getStockId().equals(line.getStockId())) {
                        item = stockItem;
                        break;
                    }
                }
                if (item == null) {
                    throw new IllegalArgumentException("Choose a stock item.");
                }
                if (line.getQuantity() == null || line.getQuantity().signum() <= 0)
                    throw new IllegalArgumentException("Quantity: enter more than 0.");
                if (item.getBaseUnit() == MeasurementUnit.PIECE && fractional(line.getQuantity()))
                    throw new IllegalArgumentException("Quantity: pieces must be a whole number.");
                if (item.isPerishable() && line.getExpiry() == null)
                    throw new IllegalArgumentException("Expiry date: " + item.getName() + " is perishable.");
                if (line.getExpiry() != null && line.getExpiry().isBefore(today))
                    throw new IllegalArgumentException("Expiry date: this date has already passed.");
                items.add(new PurchaseItem(item.getStockId(), line.getQuantity(), line.getUnitCost(), line.getExpiry()));
            }
            BigDecimal total = BigDecimal.ZERO;
            for (PurchaseItem purchaseItem : items) {
                total = total.add(purchaseItem.calculateSubtotal());
            }
            int shift = work.openShiftId(actor);
            Purchase purchase = work.purchases.receivePurchase(actor, supplierId, invoice, today, items,
                    amountPaid == null ? total : amountPaid, paymentReference,
                    shift > 0 ? Integer.toString(shift) : null);
            work.writeBack();
            int result = purchase.getTransactionId();
            state.saveChange(data);
            return result;
        }
    }

    /**
     * Throws stock away (spilled milk, expired pastries). Takes from the lots that expire
     * first and records one waste adjustment per lot, valued at that lot's cost.
     */
    public void recordWaste(StaffSession session, String stockId, BigDecimal quantity, String reason)
            throws IOException {
        if (quantity == null || quantity.signum() <= 0)
            throw new IllegalArgumentException("Quantity: enter more than 0.");
        String why = require(reason, "Reason");
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, MANAGE_INVENTORY);
            Workspace work = new Workspace(data, actor, clock);
            StockItem item = null;
            for (StockItem stockItem : data.getStockItems()) {
                if (stockItem.getStockId().equals(stockId)) {
                    item = stockItem;
                    break;
                }
            }
            if (item == null) {
                throw new IllegalArgumentException("Choose a stock item.");
            }
            if (item.getBaseUnit() == MeasurementUnit.PIECE && fractional(quantity))
                throw new IllegalArgumentException("Quantity: pieces must be a whole number.");
            List<StockBatch> lots = new ArrayList<>();
            for (StockBatch stockBatch : work.inventory.getBatches()) {
                if (stockBatch.getStockId().equals(stockId) && stockBatch.getRemainingQuantity().signum() > 0) {
                    lots.add(stockBatch);
                }
            }
            lots.sort(new Comparator<StockBatch>() {
                @Override
                public int compare(StockBatch first, StockBatch second) {
                    // Lots without an expiry date come last.
                    LocalDate firstExpiry = first.getExpiryDate() == null ? LocalDate.MAX : first.getExpiryDate();
                    LocalDate secondExpiry = second.getExpiryDate() == null ? LocalDate.MAX : second.getExpiryDate();
                    int result = firstExpiry.compareTo(secondExpiry);
                    if (result != 0) {
                        return result;
                    }
                    return first.getReceivedDate().compareTo(second.getReceivedDate());
                }
            });
            BigDecimal onHand = BigDecimal.ZERO;
            for (StockBatch stockBatch : lots) {
                onHand = onHand.add(stockBatch.getRemainingQuantity());
            }
            if (onHand.compareTo(quantity) < 0)
                throw new IllegalArgumentException("Quantity: only " + onHand.toPlainString() + " "
                        + unitLabel(item.getBaseUnit()) + " in stock.");
            BigDecimal left = quantity;
            for (StockBatch lot : lots) {
                if (left.signum() == 0) break;
                BigDecimal take = left.min(lot.getRemainingQuantity());
                data.addTransaction(work.inventory.recordAdjustment(actor, stockId, lot.getBatchId(),
                        take.negate(), why, MovementType.WASTE));
                left = left.subtract(take);
            }
            work.writeBack();
            state.saveChange(data);
        }
    }

    // ================= LOYALTY POINTS =================

    /** What one point is worth at the till in a new store. */
    public static final BigDecimal DEFAULT_POINT_VALUE = new BigDecimal("0.50");

    /** The current value of one loyalty point at the till, or null when points cannot be spent. */
    public BigDecimal pointValue(StaffSession session) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, MANAGE_BUSINESS);
        DiscountPolicy reward = new Workspace(data, actor, clock).pointsReward();
        return reward == null ? null : reward.getDiscountValue();
    }

    /**
     * Sets what one point is worth (0 turns spending off). Saved orders keep the policy they
     * used, so the old value is closed and a new one starts today.
     */
    public void setPointValue(StaffSession session, BigDecimal value) throws IOException {
        if (value == null || value.signum() < 0) throw new IllegalArgumentException("Point value: enter 0 or more.");
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, MANAGE_BUSINESS);
            int changed = 0;
            for (DiscountPolicy policy : data.getDiscounts())
                if (policy.isActive() && policy.getType() == discount.DiscountType.LOYALTY_REWARD) {
                    policy.deactivate();
                    changed = policy.getPolicyId();
                }
            if (value.signum() > 0) {
                LocalDate today = LocalDate.now(clock);
                changed = data.nextId(IdGenerator.Category.DISCOUNT_POLICY);
                data.addDiscount(new discount.DiscountPolicy(changed, "Loyalty points",
                        discount.DiscountType.LOYALTY_REWARD, value, BigDecimal.ZERO, today, today.plusYears(10),
                        false, true));
            }
            if (changed > 0) data.log(actor, Shifts.AuditLog.Action.SETTINGS, Integer.toString(changed));
            state.saveChange(data);
        }
    }

    // ================= SUPPLIERS =================

    public static class SupplierView {
        private final String id;
        private final String name;
        private final String contact;
        private final String phone;
        private final String email;
        private final String address;
        private final boolean active;

        public SupplierView(String id, String name, String contact, String phone, String email,
                String address, boolean active) {
            this.id = id;
            this.name = name;
            this.contact = contact;
            this.phone = phone;
            this.email = email;
            this.address = address;
            this.active = active;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getContact() {
            return contact;
        }

        public String getPhone() {
            return phone;
        }

        public String getEmail() {
            return email;
        }

        public String getAddress() {
            return address;
        }

        public boolean isActive() {
            return active;
        }

        @Override public String toString() { return name; }
    }

    public List<SupplierView> suppliers(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_SUPPLIERS, RECORD_PURCHASE);
        List<Supplier> sorted = new ArrayList<>(data.getSuppliers());
        sorted.sort(new Comparator<Supplier>() {
            @Override
            public int compare(Supplier first, Supplier second) {
                if (first.isActive() != second.isActive()) {
                    return first.isActive() ? -1 : 1;
                }
                return first.getCompanyName().compareToIgnoreCase(second.getCompanyName());
            }
        });
        List<SupplierView> result = new ArrayList<>();
        for (Supplier supplier : sorted) {
            result.add(new SupplierView(supplier.getSupplierId(), supplier.getCompanyName(), supplier.getContactPerson(),
                    supplier.getPhone(), supplier.getEmail(), supplier.getAddress(), supplier.isActive()));
        }
        return Collections.unmodifiableList(result);
    }

    public SupplierView addSupplier(StaffSession session, String companyName, String contactPerson, String phone,
                                    String email, String address) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, MANAGE_SUPPLIERS);
            Workspace work = new Workspace(data, actor, clock);
            Supplier added = work.suppliers.createSupplier(actor, work.ids, companyName, contactPerson,
                    phone, email, address, "");
            work.writeBack();
            SupplierView result = new SupplierView(added.getSupplierId(), added.getCompanyName(), added.getContactPerson(),
                    added.getPhone(), added.getEmail(), added.getAddress(), true);
            state.saveChange(data);
            return result;
        }
    }

    /** Changes a supplier's name and contact details; the supplier stays active. */
    public SupplierView updateSupplier(StaffSession session, String supplierId, String companyName,
                                       String contactPerson, String phone, String email, String address)
            throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, MANAGE_SUPPLIERS);
            Workspace work = new Workspace(data, actor, clock);
            Supplier saved = work.suppliers.findSupplier(supplierId);
            if (!saved.isActive()) throw new IllegalStateException("This supplier is inactive.");
            work.suppliers.updateSupplier(actor, new Supplier(supplierId, companyName, contactPerson,
                    phone, email, address, saved.getNotes()));
            Supplier updated = work.suppliers.findSupplier(supplierId);
            SupplierView result = new SupplierView(updated.getSupplierId(), updated.getCompanyName(), updated.getContactPerson(),
                    updated.getPhone(), updated.getEmail(), updated.getAddress(), updated.isActive());
            state.saveChange(data);
            return result;
        }
    }

    /** A delivery from a supplier: what the invoice came to and what was paid. */
    public static class DeliveryView {
        private final int id;
        private final LocalDate received;
        private final String invoice;
        private final int lines;
        private final BigDecimal total;
        private final BigDecimal paid;

        public DeliveryView(int id, LocalDate received, String invoice, int lines, BigDecimal total,
                BigDecimal paid) {
            this.id = id;
            this.received = received;
            this.invoice = invoice;
            this.lines = lines;
            this.total = total;
            this.paid = paid;
        }

        public int getId() {
            return id;
        }

        public LocalDate getReceived() {
            return received;
        }

        public String getInvoice() {
            return invoice;
        }

        public int getLines() {
            return lines;
        }

        public BigDecimal getTotal() {
            return total;
        }

        public BigDecimal getPaid() {
            return paid;
        }
    }

    /** A supplier's deliveries, newest first. */
    public List<DeliveryView> deliveries(StaffSession session, String supplierId) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_SUPPLIERS, RECORD_PURCHASE);
        List<Purchase> sorted = new ArrayList<>();
        for (Transaction transaction : data.getTransactions()) {
            if (transaction instanceof Purchase) {
                Purchase purchase = (Purchase) transaction;
                if (purchase.getSupplierId().equals(supplierId)) {
                    sorted.add(purchase);
                }
            }
        }
        sorted.sort(new Comparator<Purchase>() {
            @Override
            public int compare(Purchase first, Purchase second) {
                int result = second.getReceivedDate().compareTo(first.getReceivedDate());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(second.getTransactionId(), first.getTransactionId());
            }
        });
        List<DeliveryView> result = new ArrayList<>();
        for (Purchase purchase : sorted) {
            result.add(new DeliveryView(purchase.getTransactionId(), purchase.getReceivedDate(), purchase.getInvoiceNumber(),
                    purchase.getItems().size(), purchase.getTotal(), purchase.getAmountPaid()));
        }
        return Collections.unmodifiableList(result);
    }

    /** Suppliers are deactivated, never deleted, so old deliveries keep their supplier. */
    public void deactivateSupplier(StaffSession session, String supplierId) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, MANAGE_SUPPLIERS);
            new Workspace(data, actor, clock).suppliers.removeSupplier(actor, supplierId);
            state.saveChange(data);
        }
    }

    // ================= MENU =================

    public List<ProductView> products(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_PRODUCTS, MANAGE_INVENTORY);
        List<ProductView> sorted = new ArrayList<>();
        for (ProductView productView : products(data)) {
            if (productView.isActive()) {
                sorted.add(productView);
            }
        }
        sorted.sort(new Comparator<ProductView>() {
            @Override
            public int compare(ProductView first, ProductView second) {
                int result = first.getCategory().compareToIgnoreCase(second.getCategory());
                if (result != 0) {
                    return result;
                }
                return first.getName().compareToIgnoreCase(second.getName());
            }
        });
        return Collections.unmodifiableList(sorted);
    }

    /** A ready-made item sold by the piece, such as a cookie or a bottle of water. */
    public ProductView addItem(StaffSession session, String name, String categoryId, BigDecimal price,
                               String stockId) throws IOException {
        String clean = require(name, "Item name");
        checkPrice(price, "Price");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            checkNewProduct(data, clean, categoryId);
            StockItem stock = null;
            for (StockItem stockItem : data.getStockItems()) {
                if (stockItem.getStockId().equals(stockId)) {
                    stock = stockItem;
                    break;
                }
            }
            if (stock == null) {
                throw new IllegalArgumentException(
                            "Stock item: choose what this item takes from stock.");
            }
            if (stock.getBaseUnit() != MeasurementUnit.PIECE)
                throw new IllegalArgumentException("Stock item: an item sold by the piece needs stock counted in pieces.");
            String id = Integer.toString(data.nextId(IdGenerator.Category.PRODUCT));
            data.addProduct(new UnitProduct(id, sku(clean, id), clean, "", categoryId, price, null, stockId));
            ProductView result = find(products(data), id);
            state.saveChange(data);
            return result;
        }
    }

    /** A drink or other made-to-order item, with one recipe per size. */
    public ProductView addDrink(StaffSession session, String name, String categoryId, int preparationMinutes,
                                List<Size> sizes) throws IOException {
        String clean = require(name, "Drink name");
        if (preparationMinutes < 0 || preparationMinutes > 120)
            throw new IllegalArgumentException("Preparation time: enter 0 to 120 minutes.");
        if (sizes == null || sizes.isEmpty())
            throw new IllegalArgumentException("Sizes: add at least one size.");
        Set<String> names = new HashSet<>();
        for (Size size : sizes) {
            String sizeName = require(size.getName(), "Size name");
            if (!names.add(sizeName.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Size name: \"" + sizeName + "\" is listed twice.");
            checkPrice(size.getPrice(), sizeName + " price");
            if (size.getRecipe().isEmpty())
                throw new IllegalArgumentException(sizeName + " recipe: add at least one ingredient.");
        }
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            LiveStore.resolve(data, session, MANAGE_RECIPES);
            checkNewProduct(data, clean, categoryId);
            Map<String, StockItem> stock = new HashMap<>();
            for (StockItem stockItem : data.getStockItems()) {
                stock.put(stockItem.getStockId(), stockItem);
            }
            String id = Integer.toString(data.nextId(IdGenerator.Category.PRODUCT));
            MenuItem drink = new MenuItem(id, sku(clean, id), clean, "", categoryId, sizes.get(0).getPrice(), null,
                    preparationMinutes);
            int n = 0;
            for (Size size : sizes) {
                n++;
                Recipe recipe = new Recipe("R" + id + "-" + n, clean + " " + size.getName().strip());
                Set<String> used = new HashSet<>();
                for (Ingredient ingredient : size.getRecipe()) {
                    StockItem item = stock.get(ingredient.getStockId());
                    String label = size.getName().strip() + " recipe";
                    if (item == null) throw new IllegalArgumentException(label + ": choose a stock item.");
                    if (!used.add(item.getStockId()))
                        throw new IllegalArgumentException(label + ": " + item.getName() + " is listed twice.");
                    BigDecimal amount = ingredient.getQuantity();
                    if (amount == null || amount.signum() <= 0)
                        throw new IllegalArgumentException(label + ": enter how much " + item.getName() + " it uses.");
                    if (item.getBaseUnit() == MeasurementUnit.PIECE && fractional(amount))
                        throw new IllegalArgumentException(label + ": " + item.getName() + " is counted in whole pieces.");
                    recipe.addIngredient(new RecipeItem(item.getStockId(), amount));
                }
                data.addRecipe(recipe);
                drink.addVariant(new DrinkVariant("V" + n, size.getName().strip(), size.getPrice(), recipe));
            }
            data.addProduct(drink);
            ProductView result = find(products(data), id);
            state.saveChange(data);
            return result;
        }
    }

    /** Changes an item's price, or one size's price when {@code sizeName} is given. */
    public void setPrice(StaffSession session, String productId, String sizeName, BigDecimal price)
            throws IOException {
        checkPrice(price, "Price");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Product product = product(data, productId);
            if (product instanceof MenuItem) {
                MenuItem drink = (MenuItem) product;
                List<DrinkVariant> sizes = drink.getAvailableVariants();
                DrinkVariant size = findSize(sizes, sizeName);
                size.setPrice(price);
                if (size == sizes.get(0)) drink.setPrice(price);
            } else {
                product.setPrice(price);
            }
            state.saveChange(data);
        }
    }

    private static DrinkVariant findSize(List<DrinkVariant> sizes, String sizeName) {
        if (sizeName == null && sizes.size() == 1) {
            return sizes.get(0);
        }
        List<String> names = new ArrayList<>();
        for (DrinkVariant size : sizes) {
            if (sizeName != null && size.getSizeName().equalsIgnoreCase(sizeName.strip())) {
                return size;
            }
            names.add(size.getSizeName());
        }
        throw new IllegalArgumentException("Size: choose one of " + String.join(", ", names) + ".");
    }

    /** Updates an existing product's name and category. */
    public void updateProduct(StaffSession session, String productId, String name, String categoryId)
            throws IOException {
        String clean = require(name, "Item name");
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Product target = product(data, productId);
            boolean found = false;
            for (Category category : data.getCategories()) {
                if (category.getCategoryId().equals(categoryId) && category.isActive()) {
                    found = true;
                }
            }
            if (!found)
                throw new IllegalArgumentException("Category: choose a category first.");
            for (Product other : data.getProducts()) {
                if (other != target && other.isActive() && other.getName().equalsIgnoreCase(clean)) {
                    throw new IllegalArgumentException("Name: \"" + clean + "\" is already on the menu.");
                }
            }
            target.setName(clean);
            target.setCategoryId(categoryId);
            state.saveChange(data);
        }
    }

    /** Hides an item from the till (sold out, seasonal) without deleting it. */
    public void setAvailable(StaffSession session, String productId, boolean available) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            product(data, productId).setAvailability(available);
            state.saveChange(data);
        }
    }

    /** Removes an item from the menu. Past receipts keep it. */
    public void removeProduct(StaffSession session, String productId) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            product(data, productId).deactivate();
            state.saveChange(data);
        }
    }

    private List<ProductView> products(AppState data) {
        Map<String, String> categories = new HashMap<>();
        for (Category category : data.getCategories()) {
            categories.put(category.getCategoryId(), category.getName());
        }
        List<ProductView> views = new ArrayList<>();
        for (Product p : data.getProducts()) {
            List<SizeView> sizes = new ArrayList<>();
            if (p instanceof MenuItem) {
                for (DrinkVariant variant : ((MenuItem) p).getAvailableVariants()) {
                    sizes.add(new SizeView(variant.getSizeName(), variant.getPrice()));
                }
            }
            String stockName = "";
            for (StockItem stockItem : data.getStockItems()) {
                if (stockItem.getStockId().equals(p.getStockId())) {
                    stockName = stockItem.getName();
                    break;
                }
            }
            views.add(new ProductView(p.getProductId(), p.getSku(), p.getName(),
                    categories.getOrDefault(p.getCategoryId(), "?"), p instanceof MenuItem,
                    sizes.isEmpty() ? p.getBasePrice() : sizes.get(0).getPrice(), sizes, stockName,
                    p.isAvailable(), p.isActive()));
        }
        return views;
    }

    private static ProductView find(List<ProductView> views, String id) {
        for (ProductView productView : views) {
            if (productView.getId().equals(id)) {
                return productView;
            }
        }
        throw new java.util.NoSuchElementException("No value present");
    }

    private static Product product(AppState data, String id) {
        for (Product product : data.getProducts()) {
            if (product.getProductId().equals(id) && product.isActive()) {
                return product;
            }
        }
        throw new IllegalArgumentException("Choose a menu item.");
    }

    private static void checkNewProduct(AppState data, String name, String categoryId) {
        boolean found = false;
        for (Category category : data.getCategories()) {
            if (category.getCategoryId().equals(categoryId) && category.isActive()) {
                found = true;
            }
        }
        if (!found)
            throw new IllegalArgumentException("Category: choose a category first.");
        for (Product product : data.getProducts())
            if (product.isActive() && product.getName().equalsIgnoreCase(name))
                throw new IllegalArgumentException("Name: \"" + name + "\" is already on the menu.");
    }

    private static String sku(String name, String id) {
        String letters = name.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return (letters.isEmpty() ? "ITEM" : letters.substring(0, Math.min(4, letters.length()))) + "-" + id;
    }

    // ================= HELPERS =================

    private static void checkPrice(BigDecimal price, String label) {
        if (price == null || price.signum() < 0)
            throw new IllegalArgumentException(label + ": enter 0 or more.");
        if (price.stripTrailingZeros().scale() > 2)
            throw new IllegalArgumentException(label + ": use at most 2 decimal places.");
    }

    private static boolean fractional(BigDecimal value) {
        return value.stripTrailingZeros().scale() > 0;
    }

    private static String require(String value, String label) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException(label + ": enter a value.");
        String clean = value.strip();
        if (clean.length() > 60) throw new IllegalArgumentException(label + ": use at most 60 characters.");
        for (char c : clean.toCharArray())
            if (Character.isISOControl(c)) throw new IllegalArgumentException(label + ": remove special characters.");
        return clean;
    }

    /** The first unused ID such as C5, given the IDs already in use. */
    private static String freeId(String prefix, List<String> used) {
        int n = used.size() + 1;
        while (used.contains(prefix + n)) n++;
        return prefix + n;
    }

    /** Short unit name for forms and tables. */
    public static String unitLabel(MeasurementUnit unit) {
        switch (unit) {
            case GRAM:
                return "g";
            case KILOGRAM:
                return "kg";
            case MILLILITER:
                return "ml";
            case LITER:
                return "L";
            case PIECE:
                return "pcs";
            default:
                throw new IllegalStateException("Unexpected value: " + (unit));
        }
    }
}
