package store;

import Setup.CoffeeShop;
import authentication_and_security.Employee;
import authentication_and_security.Password;
import authentication_and_security.StaffAdministration;
import authentication_and_security.StaffAdministration.Role;
import inventory.MeasurementUnit;
import inventory.MovementType;
import inventory.StockBatch;
import inventory.StockItem;
import inventory.StockMovement;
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
import transaction.purchase.PurchaseItem;
import util.IdGenerator;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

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

    public record StaffMember(String id, String fullName, String username, Role role, String phone,
                              String email, boolean active) {
        @Override
        public String toString() {
            return fullName + " (" + role.label() + (active ? "" : ", inactive") + ")";
        }
    }

    public record CategoryView(String id, String name, int products) {
        @Override
        public String toString() { return name; }
    }

    public record StockView(String id, String name, MeasurementUnit unit, BigDecimal onHand,
                            BigDecimal reorderLevel, BigDecimal targetLevel, boolean perishable) {
        public boolean low() { return onHand.compareTo(reorderLevel) <= 0; }

        @Override
        public String toString() { return name + " (" + unitLabel(unit) + ")"; }
    }

    public record SizeView(String name, BigDecimal price) { }

    public record ProductView(String id, String sku, String name, String category, boolean drink,
                              BigDecimal price, List<SizeView> sizes, String stockName,
                              boolean available, boolean active) {
        @Override
        public String toString() { return name; }
    }

    /** Amount of one stock item, in its base unit (grams, millilitres or pieces). */
    public record Ingredient(String stockId, BigDecimal quantity) { }

    public record Size(String name, BigDecimal price, List<Ingredient> recipe) {
        public Size {
            recipe = List.copyOf(recipe);
        }
    }

    public record ShopDetails(String name, String address, String phone, String email) { }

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
        return data.getEmployees().stream()
                .sorted(Comparator.comparing((Employee e) -> !e.isActive())
                        .thenComparing(e -> Role.of(e).ordinal())
                        .thenComparing(Employee::getFullName, String.CASE_INSENSITIVE_ORDER))
                .map(BackOffice::view).toList();
    }

    /** Owners add any role. Managers add cashiers and baristas. */
    public StaffMember addStaff(StaffSession session, Role role, String fullName, String phone, String email,
                                String username, char[] password) throws IOException {
        char[] secret = password == null ? null : password.clone();
        try {
            if (username != null && !username.isBlank() && !username.strip().matches("[A-Za-z0-9._-]{3,30}"))
                throw new IllegalArgumentException(
                        "Username: use 3 to 30 letters, digits, dots, dashes or underscores.");
            return state.update(data -> {
                Employee actor = LiveStore.resolve(data, session, MANAGE_EMPLOYEES);
                for (Employee existing : data.getEmployees())
                    if (username != null && existing.getUsername().equalsIgnoreCase(username.strip()))
                        throw new IllegalArgumentException("Username: \"" + username.strip() + "\" is taken.");
                return view(StaffAdministration.add(data, actor, role, fullName, phone, email,
                        username == null ? null : username.strip(), secret, LocalDate.now(clock)));
            });
        } finally {
            Password.clear(secret);
            Password.clear(password);
        }
    }

    public void updateContact(StaffSession session, String id, String fullName, String phone, String email)
            throws IOException {
        state.update(data -> {
            StaffAdministration.updateContact(data, LiveStore.resolve(data, session, MANAGE_EMPLOYEES), id,
                    fullName, phone, email);
            return null;
        });
    }

    public void resetPassword(StaffSession session, String id, char[] password) throws IOException {
        char[] secret = password == null ? null : password.clone();
        try {
            state.update(data -> {
                StaffAdministration.resetPassword(data, LiveStore.resolve(data, session, MANAGE_EMPLOYEES), id,
                        secret);
                return null;
            });
        } finally {
            Password.clear(secret);
            Password.clear(password);
        }
    }

    public void deactivate(StaffSession session, String id) throws IOException {
        state.update(data -> {
            StaffAdministration.deactivate(data, LiveStore.resolve(data, session, MANAGE_EMPLOYEES), id);
            return null;
        });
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
        require(details.name(), "Shop name");
        require(details.address(), "Address");
        if (details.phone() == null || !details.phone().strip().matches("[+0-9 ()-]*[0-9][0-9 ()-]*"))
            throw new IllegalArgumentException("Phone: use digits, spaces, +, - or brackets.");
        if (details.email() == null || !details.email().strip().matches("[^ @]+@[^ @]+[.][^ @]+"))
            throw new IllegalArgumentException("Email: enter an address such as hello@example.com.");
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_BUSINESS);
            CoffeeShop current = data.getCoffeeShop();
            if (current == null || current.getSettings() == null)
                throw new IllegalStateException("Finish the store setup first.");
            String id = current.getBusinessId() == null ? "1" : current.getBusinessId();
            data.setCoffeeShop(new CoffeeShop(id, details.name().strip(), details.address().strip(),
                    details.phone().strip(), details.email().strip(),
                    current.getLogoPath() == null ? "" : current.getLogoPath(), current.getSettings()));
            return null;
        });
    }

    // ================= CATEGORIES =================

    public List<CategoryView> categories(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_PRODUCTS, MANAGE_INVENTORY);
        Map<String, Long> counts = data.getProducts().stream().filter(Product::isActive)
                .collect(Collectors.groupingBy(Product::getCategoryId, Collectors.counting()));
        return data.getCategories().stream().filter(Category::isActive)
                .map(c -> new CategoryView(c.getCategoryId(), c.getName(),
                        counts.getOrDefault(c.getCategoryId(), 0L).intValue()))
                .toList();
    }

    public CategoryView addCategory(StaffSession session, String name) throws IOException {
        String clean = require(name, "Category name");
        return state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            return new CategoryView(newCategory(data, clean), clean, 0);
        });
    }

    /** Renames an existing active category. Duplicate names are rejected. */
    public void renameCategory(StaffSession session, String categoryId, String newName) throws IOException {
        String clean = require(newName, "Category name");
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Category target = data.getCategories().stream()
                    .filter(c -> c.getCategoryId().equals(categoryId) && c.isActive())
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Choose a category first."));
            for (Category other : data.getCategories()) {
                if (other != target && other.isActive() && other.getName().equalsIgnoreCase(clean)) {
                    throw new IllegalArgumentException("Category name: \"" + clean + "\" already exists.");
                }
            }
            target.rename(clean);
            return null;
        });
    }

    /** Adds the starter categories the store does not have yet. Returns the names added. */
    public List<String> addStarterCategories(StaffSession session) throws IOException {
        return state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Set<String> existing = data.getCategories().stream()
                    .map(c -> c.getName().toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
            List<String> added = new ArrayList<>();
            for (String name : STARTER_CATEGORIES) {
                if (existing.contains(name.toLowerCase(Locale.ROOT))) continue;
                newCategory(data, name);
                added.add(name);
            }
            return List.copyOf(added);
        });
    }

    private static String newCategory(AppState data, String name) {
        for (Category category : data.getCategories())
            if (category.getName().equalsIgnoreCase(name))
                throw new IllegalArgumentException("Category name: \"" + name + "\" already exists.");
        String id = freeId("C", data.getCategories(), Category::getCategoryId);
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
                onHand.merge(batch.getStockId(), batch.getRemainingQuantity(), BigDecimal::add);
        return data.getStockItems().stream()
                .sorted(Comparator.comparing(StockItem::getName, String.CASE_INSENSITIVE_ORDER))
                .map(s -> new StockView(s.getStockId(), s.getName(), s.getBaseUnit(),
                        onHand.getOrDefault(s.getStockId(), BigDecimal.ZERO).stripTrailingZeros(),
                        s.getReorderLevel(), s.getTargetLevel(), s.isPerishable()))
                .toList();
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
        return state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_INVENTORY);
            for (StockItem item : data.getStockItems())
                if (item.getName().equalsIgnoreCase(clean))
                    throw new IllegalArgumentException("Stock item name: \"" + clean + "\" already exists.");
            String id = freeId("S", data.getStockItems(), StockItem::getStockId);
            data.addStockItem(new StockItem(id, clean, unit, reorderLevel, targetLevel, perishable));
            return new StockView(id, clean, unit, BigDecimal.ZERO, reorderLevel, targetLevel, perishable);
        });
    }

    /** Updates an existing stock item's name and reorder/target thresholds. */
    public void updateStockItem(StaffSession session, String stockId, String name, BigDecimal reorderLevel,
                                BigDecimal targetLevel) throws IOException {
        String clean = require(name, "Stock item name");
        if (reorderLevel == null || reorderLevel.signum() < 0)
            throw new IllegalArgumentException("Reorder level: enter 0 or more.");
        if (targetLevel == null || targetLevel.compareTo(reorderLevel) < 0)
            throw new IllegalArgumentException("Target level: enter at least the reorder level.");
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_INVENTORY);
            StockItem item = data.getStockItems().stream()
                    .filter(s -> s.getStockId().equals(stockId))
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Choose a stock item first."));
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
            return null;
        });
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
    public record DeliveryLine(String stockId, BigDecimal quantity, BigDecimal unitCost, LocalDate expiry) { }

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
        return state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, RECORD_PURCHASE);
            Workspace work = new Workspace(data, actor, clock);
            LocalDate today = LocalDate.now(clock);
            List<PurchaseItem> items = new ArrayList<>();
            for (DeliveryLine line : lines) {
                StockItem item = data.getStockItems().stream().filter(s -> s.getStockId().equals(line.stockId()))
                        .findFirst().orElseThrow(() -> new IllegalArgumentException("Choose a stock item."));
                if (line.quantity() == null || line.quantity().signum() <= 0)
                    throw new IllegalArgumentException("Quantity: enter more than 0.");
                if (item.getBaseUnit() == MeasurementUnit.PIECE && fractional(line.quantity()))
                    throw new IllegalArgumentException("Quantity: pieces must be a whole number.");
                if (item.isPerishable() && line.expiry() == null)
                    throw new IllegalArgumentException("Expiry date: " + item.getName() + " is perishable.");
                if (line.expiry() != null && line.expiry().isBefore(today))
                    throw new IllegalArgumentException("Expiry date: this date has already passed.");
                items.add(new PurchaseItem(item.getStockId(), line.quantity(), line.unitCost(), line.expiry()));
            }
            BigDecimal total = items.stream().map(PurchaseItem::calculateSubtotal)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            int shift = work.openShiftId(actor);
            var purchase = work.purchases.receivePurchase(actor, supplierId, invoice, today, items,
                    amountPaid == null ? total : amountPaid, paymentReference,
                    shift > 0 ? Integer.toString(shift) : null);
            work.writeBack();
            return purchase.getTransactionId();
        });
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
        state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, MANAGE_INVENTORY);
            Workspace work = new Workspace(data, actor, clock);
            StockItem item = data.getStockItems().stream().filter(s -> s.getStockId().equals(stockId))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Choose a stock item."));
            if (item.getBaseUnit() == MeasurementUnit.PIECE && fractional(quantity))
                throw new IllegalArgumentException("Quantity: pieces must be a whole number.");
            List<StockBatch> lots = work.inventory.getBatches().stream()
                    .filter(b -> b.getStockId().equals(stockId) && b.getRemainingQuantity().signum() > 0)
                    .sorted(Comparator.comparing((StockBatch b) -> b.getExpiryDate() == null
                                    ? LocalDate.MAX : b.getExpiryDate())
                            .thenComparing(StockBatch::getReceivedDate))
                    .toList();
            BigDecimal onHand = lots.stream().map(StockBatch::getRemainingQuantity)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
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
            return null;
        });
    }

    // ================= LOYALTY POINTS =================

    /** What one point is worth at the till in a new store. */
    public static final BigDecimal DEFAULT_POINT_VALUE = new BigDecimal("0.50");

    /** The current value of one loyalty point at the till, or null when points cannot be spent. */
    public BigDecimal pointValue(StaffSession session) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, MANAGE_BUSINESS);
        var reward = new Workspace(data, actor, clock).pointsReward();
        return reward == null ? null : reward.getDiscountValue();
    }

    /**
     * Sets what one point is worth (0 turns spending off). Saved orders keep the policy they
     * used, so the old value is closed and a new one starts today.
     */
    public void setPointValue(StaffSession session, BigDecimal value) throws IOException {
        if (value == null || value.signum() < 0) throw new IllegalArgumentException("Point value: enter 0 or more.");
        state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, MANAGE_BUSINESS);
            int changed = 0;
            for (var policy : data.getDiscounts())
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
            return null;
        });
    }

    // ================= SUPPLIERS =================

    public record SupplierView(String id, String name, String contact, String phone, String email,
                               String address, boolean active) {
        @Override public String toString() { return name; }
    }

    public List<SupplierView> suppliers(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_SUPPLIERS, RECORD_PURCHASE);
        return data.getSuppliers().stream()
                .sorted(Comparator.comparing((Supplier s) -> !s.isActive())
                        .thenComparing(Supplier::getCompanyName, String.CASE_INSENSITIVE_ORDER))
                .map(s -> new SupplierView(s.getSupplierId(), s.getCompanyName(), s.getContactPerson(),
                        s.getPhone(), s.getEmail(), s.getAddress(), s.isActive()))
                .toList();
    }

    public SupplierView addSupplier(StaffSession session, String companyName, String contactPerson, String phone,
                                    String email, String address) throws IOException {
        return state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, MANAGE_SUPPLIERS);
            Workspace work = new Workspace(data, actor, clock);
            Supplier added = work.suppliers.createSupplier(actor, work.ids, companyName, contactPerson,
                    phone, email, address, "");
            work.writeBack();
            return new SupplierView(added.getSupplierId(), added.getCompanyName(), added.getContactPerson(),
                    added.getPhone(), added.getEmail(), added.getAddress(), true);
        });
    }

    /** Changes a supplier's name and contact details; the supplier stays active. */
    public SupplierView updateSupplier(StaffSession session, String supplierId, String companyName,
                                       String contactPerson, String phone, String email, String address)
            throws IOException {
        return state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, MANAGE_SUPPLIERS);
            Workspace work = new Workspace(data, actor, clock);
            Supplier saved = work.suppliers.findSupplier(supplierId);
            if (!saved.isActive()) throw new IllegalStateException("This supplier is inactive.");
            work.suppliers.updateSupplier(actor, new Supplier(supplierId, companyName, contactPerson,
                    phone, email, address, saved.getNotes()));
            Supplier updated = work.suppliers.findSupplier(supplierId);
            return new SupplierView(updated.getSupplierId(), updated.getCompanyName(), updated.getContactPerson(),
                    updated.getPhone(), updated.getEmail(), updated.getAddress(), updated.isActive());
        });
    }

    /** A delivery from a supplier: what the invoice came to and what was paid. */
    public record DeliveryView(int id, LocalDate received, String invoice, int lines, BigDecimal total,
                               BigDecimal paid) { }

    /** A supplier's deliveries, newest first. */
    public List<DeliveryView> deliveries(StaffSession session, String supplierId) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_SUPPLIERS, RECORD_PURCHASE);
        return data.getTransactions().stream()
                .filter(t -> t instanceof transaction.purchase.Purchase p && p.getSupplierId().equals(supplierId))
                .map(t -> (transaction.purchase.Purchase) t)
                .sorted(Comparator.comparing(transaction.purchase.Purchase::getReceivedDate)
                        .thenComparingInt(transaction.purchase.Purchase::getTransactionId).reversed())
                .map(p -> new DeliveryView(p.getTransactionId(), p.getReceivedDate(), p.getInvoiceNumber(),
                        p.getItems().size(), p.getTotal(), p.getAmountPaid()))
                .toList();
    }

    /** Suppliers are deactivated, never deleted, so old deliveries keep their supplier. */
    public void deactivateSupplier(StaffSession session, String supplierId) throws IOException {
        state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, MANAGE_SUPPLIERS);
            new Workspace(data, actor, clock).suppliers.removeSupplier(actor, supplierId);
            return null;
        });
    }

    // ================= MENU =================

    public List<ProductView> products(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_PRODUCTS, MANAGE_INVENTORY);
        return products(data).stream().filter(ProductView::active)
                .sorted(Comparator.comparing(ProductView::category, String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(ProductView::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** A ready-made item sold by the piece, such as a cookie or a bottle of water. */
    public ProductView addItem(StaffSession session, String name, String categoryId, BigDecimal price,
                               String stockId) throws IOException {
        String clean = require(name, "Item name");
        checkPrice(price, "Price");
        return state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            checkNewProduct(data, clean, categoryId);
            StockItem stock = data.getStockItems().stream().filter(s -> s.getStockId().equals(stockId))
                    .findFirst().orElseThrow(() -> new IllegalArgumentException(
                            "Stock item: choose what this item takes from stock."));
            if (stock.getBaseUnit() != MeasurementUnit.PIECE)
                throw new IllegalArgumentException("Stock item: an item sold by the piece needs stock counted in pieces.");
            String id = Integer.toString(data.nextId(IdGenerator.Category.PRODUCT));
            data.addProduct(new UnitProduct(id, sku(clean, id), clean, "", categoryId, price, null, stockId));
            return find(products(data), id);
        });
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
            String sizeName = require(size.name(), "Size name");
            if (!names.add(sizeName.toLowerCase(Locale.ROOT)))
                throw new IllegalArgumentException("Size name: \"" + sizeName + "\" is listed twice.");
            checkPrice(size.price(), sizeName + " price");
            if (size.recipe().isEmpty())
                throw new IllegalArgumentException(sizeName + " recipe: add at least one ingredient.");
        }
        return state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            LiveStore.resolve(data, session, MANAGE_RECIPES);
            checkNewProduct(data, clean, categoryId);
            Map<String, StockItem> stock = data.getStockItems().stream()
                    .collect(Collectors.toMap(StockItem::getStockId, Function.identity()));
            String id = Integer.toString(data.nextId(IdGenerator.Category.PRODUCT));
            MenuItem drink = new MenuItem(id, sku(clean, id), clean, "", categoryId, sizes.get(0).price(), null,
                    preparationMinutes);
            int n = 0;
            for (Size size : sizes) {
                n++;
                Recipe recipe = new Recipe("R" + id + "-" + n, clean + " " + size.name().strip());
                Set<String> used = new HashSet<>();
                for (Ingredient ingredient : size.recipe()) {
                    StockItem item = stock.get(ingredient.stockId());
                    String label = size.name().strip() + " recipe";
                    if (item == null) throw new IllegalArgumentException(label + ": choose a stock item.");
                    if (!used.add(item.getStockId()))
                        throw new IllegalArgumentException(label + ": " + item.getName() + " is listed twice.");
                    BigDecimal amount = ingredient.quantity();
                    if (amount == null || amount.signum() <= 0)
                        throw new IllegalArgumentException(label + ": enter how much " + item.getName() + " it uses.");
                    if (item.getBaseUnit() == MeasurementUnit.PIECE && fractional(amount))
                        throw new IllegalArgumentException(label + ": " + item.getName() + " is counted in whole pieces.");
                    recipe.addIngredient(new RecipeItem(item.getStockId(), amount));
                }
                data.addRecipe(recipe);
                drink.addVariant(new DrinkVariant("V" + n, size.name().strip(), size.price(), recipe));
            }
            data.addProduct(drink);
            return find(products(data), id);
        });
    }

    /** Changes an item's price, or one size's price when {@code sizeName} is given. */
    public void setPrice(StaffSession session, String productId, String sizeName, BigDecimal price)
            throws IOException {
        checkPrice(price, "Price");
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Product product = product(data, productId);
            if (product instanceof MenuItem drink) {
                List<DrinkVariant> sizes = drink.getAvailableVariants();
                DrinkVariant size = sizeName == null && sizes.size() == 1 ? sizes.get(0)
                        : sizes.stream().filter(v -> v.getSizeName().equalsIgnoreCase(
                                sizeName == null ? "" : sizeName.strip())).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("Size: choose one of "
                                + sizes.stream().map(DrinkVariant::getSizeName).collect(Collectors.joining(", "))
                                + "."));
                size.setPrice(price);
                if (size == sizes.get(0)) drink.setPrice(price);
            } else {
                product.setPrice(price);
            }
            return null;
        });
    }

    /** Updates an existing product's name and category. */
    public void updateProduct(StaffSession session, String productId, String name, String categoryId)
            throws IOException {
        String clean = require(name, "Item name");
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            Product target = product(data, productId);
            if (data.getCategories().stream().noneMatch(c -> c.getCategoryId().equals(categoryId) && c.isActive()))
                throw new IllegalArgumentException("Category: choose a category first.");
            for (Product other : data.getProducts()) {
                if (other != target && other.isActive() && other.getName().equalsIgnoreCase(clean)) {
                    throw new IllegalArgumentException("Name: \"" + clean + "\" is already on the menu.");
                }
            }
            target.setName(clean);
            target.setCategoryId(categoryId);
            return null;
        });
    }

    /** Hides an item from the till (sold out, seasonal) without deleting it. */
    public void setAvailable(StaffSession session, String productId, boolean available) throws IOException {
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            product(data, productId).setAvailability(available);
            return null;
        });
    }

    /** Removes an item from the menu. Past receipts keep it. */
    public void removeProduct(StaffSession session, String productId) throws IOException {
        state.update(data -> {
            LiveStore.resolve(data, session, MANAGE_PRODUCTS);
            product(data, productId).deactivate();
            return null;
        });
    }

    private List<ProductView> products(AppState data) {
        Map<String, String> categories = data.getCategories().stream()
                .collect(Collectors.toMap(Category::getCategoryId, Category::getName));
        List<ProductView> views = new ArrayList<>();
        for (Product p : data.getProducts()) {
            List<SizeView> sizes = p instanceof MenuItem drink ? drink.getAvailableVariants().stream()
                    .map(v -> new SizeView(v.getSizeName(), v.getPrice())).toList() : List.of();
            String stockName = p.getStockId() == null ? "" : data.getStockItems().stream()
                    .filter(s -> s.getStockId().equals(p.getStockId())).map(StockItem::getName)
                    .findFirst().orElse("");
            views.add(new ProductView(p.getProductId(), p.getSku(), p.getName(),
                    categories.getOrDefault(p.getCategoryId(), "?"), p instanceof MenuItem,
                    sizes.isEmpty() ? p.getBasePrice() : sizes.get(0).price(), sizes, stockName,
                    p.isAvailable(), p.isActive()));
        }
        return views;
    }

    private static ProductView find(List<ProductView> views, String id) {
        return views.stream().filter(v -> v.id().equals(id)).findFirst().orElseThrow();
    }

    private static Product product(AppState data, String id) {
        return data.getProducts().stream().filter(p -> p.getProductId().equals(id) && p.isActive())
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Choose a menu item."));
    }

    private static void checkNewProduct(AppState data, String name, String categoryId) {
        if (data.getCategories().stream().noneMatch(c -> c.getCategoryId().equals(categoryId) && c.isActive()))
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

    private static <T> String freeId(String prefix, List<T> records, Function<T, String> getId) {
        Set<String> used = records.stream().map(getId).collect(Collectors.toSet());
        int n = records.size() + 1;
        while (used.contains(prefix + n)) n++;
        return prefix + n;
    }

    /** Short unit name for forms and tables. */
    public static String unitLabel(MeasurementUnit unit) {
        return switch (unit) {
            case GRAM -> "g";
            case KILOGRAM -> "kg";
            case MILLILITER -> "ml";
            case LITER -> "L";
            case PIECE -> "pcs";
        };
    }
}
