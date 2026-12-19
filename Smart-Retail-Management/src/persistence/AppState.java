package persistence;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import java.util.EnumMap;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Function;
import util.IdGenerator;

// Mina - Business and Employee Management
import authentication_and_security.Employee;
import authentication_and_security.EmployeeRecord;
import authentication_and_security.Permission;
import Shifts.Shift;
import Shifts.AuditLog;
import Setup.CoffeeShop;

// Moaaz - Products and Inventory
import product.Product;
import product.Category;
import product.Recipe;
import product.MenuItem;
import inventory.StockItem;
import inventory.StockBatch;
import inventory.StockMovement;
import inventory.MeasurementUnit;
import inventory.MovementType;
import supplier.Supplier;
import transaction.purchase.Purchase;
import inventory.StockAdjustment;
import expense_transaction_queries.Expense;

// Ahmed - Orders and Transactions
import transaction.Transaction;
import transaction.sale.Sale;
import transaction.returns.Return;
import order.Order;
import kitchen.KitchenTicket;
import discount.DiscountPolicy;
import receipt.Receipt;

// Joe - Customers and Loyalty
import customer_loyalty.Customer;
import customer_loyalty.LoyaltyAccount;
import customer_loyalty.LoyaltyMovement;


public class AppState {

    // Business and Employee Management
    private CoffeeShop coffeeShop;
    private List<Employee> employees;
    private List<Shift> shifts;
    private  List<AuditLog> auditLogs;

    // Products, Inventory and Purchasing
    private List<Product> products;
    private List<Category> categories;
    private List<Recipe> recipes;
    private List<StockItem> stockItems;
    private List<StockBatch> batches;
    private List<StockMovement> stockMovements;
    private List<Supplier>  suppliers;

    // Orders, Transactions and POS
    private List<Transaction> transactions;
    private List<Order> orders;
    private List<KitchenTicket> kitchenTickets;
    private List<DiscountPolicy> discounts;
    private List<Receipt> receipts;

    // Customers, Loyalty
    private List<Customer> customers;
    private List<LoyaltyAccount> loyaltyAccounts;
    private List<LoyaltyMovement> loyaltyMovements;

    // Add notification storage and snapshot support when Mohamed supplies the model.

    // System Management
    private IdGenerator idGenerator;
    private Map<String, Integer> orderCounters;
    private Map<String, Integer> receiptCounters;
    private long version;

    public AppState() {
        this(Map.of());
    }

    /** Restore the last issued entity IDs before loading records. */
    public AppState(Map<IdGenerator.Category, Integer> savedIdCounters) {
        idGenerator = new IdGenerator(savedIdCounters);

        // Business and Employee Management
        coffeeShop = null;
        employees = new ArrayList<>();
        shifts = new ArrayList<>();
        auditLogs = new ArrayList<>();

        // Products, Inventory and Purchasing
        products = new ArrayList<>();
        categories = new ArrayList<>();
        recipes = new ArrayList<>();
        stockItems = new ArrayList<>();
        batches = new ArrayList<>();
        stockMovements = new ArrayList<>();
        suppliers = new ArrayList<>();

        // Orders, Transactions and POS
        transactions = new ArrayList<>();
        orders = new ArrayList<>();
        kitchenTickets = new ArrayList<>();
        discounts = new ArrayList<>();
        receipts = new ArrayList<>();

        // Customers, Loyalty
        customers = new ArrayList<>();
        loyaltyAccounts = new ArrayList<>();
        loyaltyMovements = new ArrayList<>();

        // System Management
        orderCounters = new HashMap<>();
        receiptCounters = new HashMap<>();
        version = 0L;
    }

    public long getVersion() {
        return version;
    }

    /**
     * Creates an independent editable state. The caller must keep the source
     * stable during copying. Validation and version increments happen separately.
     */
    public synchronized AppState createSnapshot() {
        AppState copy = new AppState(getIdCounters());
        for (Employee employee : employees) {
            copy.employees.add(EmployeeRecord.copyOf(employee));
        }
        copy.version = version;
        copy.orderCounters.putAll(orderCounters);
        copy.receiptCounters.putAll(receiptCounters);

        if (coffeeShop != null) copy.coffeeShop = new CoffeeShop(coffeeShop);
        for (Shift shift : shifts) {
            copy.shifts.add(shift.getShiftId() == null ? new Shift() : shift);
        }
        for (AuditLog log : auditLogs) {
            copy.auditLogs.add(log.getLogId() == null ? new AuditLog() : log);
        }

        SnapshotCatalog catalog = new SnapshotCatalog();
        Map<String, Product> copiedProducts = new HashMap<>();
        for (Product product : products) {
            Product cloned = catalog.copyProduct(product);
            if (copiedProducts.putIfAbsent(product.getProductId(), cloned) != null) {
                throw new IllegalStateException("Duplicate product ID " + product.getProductId());
            }
            copy.products.add(cloned);
        }
        for (Category category : categories) copy.categories.add(SnapshotCatalog.copyCategory(category));
        for (Recipe recipe : recipes) copy.recipes.add(recipe.copy());
        for (StockItem stock : stockItems) {
            copy.stockItems.add(new StockItem(stock.getStockId(), stock.getName(), stock.getBaseUnit(),
                    stock.getReorderLevel(), stock.getTargetLevel(), stock.isPerishable()));
        }
        for (StockBatch batch : batches) copy.batches.add(new StockBatch(batch));
        for (Supplier supplier : suppliers) {
            Supplier cloned = new Supplier(supplier.getSupplierId(), supplier.getCompanyName(),
                    supplier.getContactPerson(), supplier.getPhone(), supplier.getEmail(),
                    supplier.getAddress(), supplier.getNotes());
            if (!supplier.isActive()) cloned.deactivate();
            copy.suppliers.add(cloned);
        }

        // These records and their nested values are immutable. Only their lists need copying.
        copy.stockMovements.addAll(stockMovements);
        copy.receipts.addAll(receipts);
        for (Transaction transaction : transactions) {
            if (!(transaction instanceof Sale || transaction instanceof Return
                    || transaction instanceof Purchase || transaction instanceof StockAdjustment
                    || transaction instanceof Expense)) {
                throw new UnsupportedOperationException("Unknown transaction type: " + transaction.getClass());
            }
            copy.transactions.add(transaction);
        }
        for (Order order : orders) copy.orders.add(new Order(order, copiedProducts));
        for (KitchenTicket ticket : kitchenTickets) copy.kitchenTickets.add(new KitchenTicket(ticket));
        for (DiscountPolicy policy : discounts) {
            copy.discounts.add(new DiscountPolicy(policy.getPolicyId(), policy.getName(), policy.getType(),
                    policy.getDiscountValue(), policy.getMinimumOrder(), policy.getValidFrom(),
                    policy.getValidTo(), policy.isRequiresApproval(), policy.isActive()));
        }
        for (Customer customer : customers) copy.customers.add(new Customer(customer));
        for (LoyaltyAccount account : loyaltyAccounts) copy.loyaltyAccounts.add(new LoyaltyAccount(account));
        for (LoyaltyMovement movement : loyaltyMovements) {
            copy.loyaltyMovements.add(new LoyaltyMovement(movement.getMovementId(), movement.getCustomerId(),
                    movement.getTransactionId(), movement.getPointsChange(), movement.getReason(), movement.getTimestamp()));
        }
        return copy;
    }

    // ==================== BUSINESS & EMPLOYEES ====================

    public synchronized CoffeeShop getCoffeeShop() {
        return coffeeShop == null ? null : coffeeShop.copy();
    }

    public synchronized List<Employee> getEmployees() {
        return List.copyOf(employees);
    }

    public synchronized List<Shift> getShifts() {
        return List.copyOf(shifts);
    }

    public synchronized List<AuditLog> getAuditLogs() {
        return List.copyOf(auditLogs);
    }


// ==================== PRODUCTS & INVENTORY ====================

    public List<Product> getProducts() {
        return List.copyOf(products);
    }

    public List<Category> getCategories() {
        return List.copyOf(categories);
    }

    public List<Recipe> getRecipes() {
        return List.copyOf(recipes);
    }

    public List<StockItem> getStockItems() {
        return List.copyOf(stockItems);
    }

    public List<StockBatch> getBatches() {
        return List.copyOf(batches);
    }

    public List<StockMovement> getStockMovements() {
        return List.copyOf(stockMovements);
    }

    public List<Supplier> getSuppliers() {
        return List.copyOf(suppliers);
    }


// ==================== ORDERS & TRANSACTIONS ====================

    public List<Transaction> getTransactions() {
        return List.copyOf(transactions);
    }

    public List<Order> getOrders() {
        return List.copyOf(orders);
    }

    public List<KitchenTicket> getKitchenTickets() {
        return List.copyOf(kitchenTickets);
    }

    public List<DiscountPolicy> getDiscounts() {
        return List.copyOf(discounts);
    }

    public List<Receipt> getReceipts() {
        return List.copyOf(receipts);
    }


// ==================== CUSTOMERS & LOYALTY ====================

    public List<Customer> getCustomers() {
        return List.copyOf(customers);
    }


    public List<LoyaltyAccount> getLoyaltyAccounts() {
        return List.copyOf(loyaltyAccounts);
    }

    public List<LoyaltyMovement> getLoyaltyMovements() {
        return List.copyOf(loyaltyMovements);
    }


// ==================== SYSTEM MANAGEMENT ====================

    public Map<String, Integer> getOrderCounters() {
        return Map.copyOf(orderCounters);
    }

    public Map<String, Integer> getReceiptCounters() {
        return Map.copyOf(receiptCounters);
    }
    // ==================== HELPER METHODS ====================

    // Generic method to prevent adding null objects
    private <T> void addToList(List<T> list, T item) {

        if (item == null) {
            throw new IllegalArgumentException("Item cannot be null");
        }

        list.add(item);
    }


// ==================== BUSINESS & EMPLOYEES ====================

    public synchronized void setCoffeeShop(CoffeeShop coffeeShop) {

        if (coffeeShop == null) {
            throw new IllegalArgumentException("Coffee shop cannot be null");
        }

        this.coffeeShop = coffeeShop.copy();
    }

    public synchronized void addEmployee(Employee employee) {
        if (employee == null) {
            throw new IllegalArgumentException("Employee is required");
        }
        for (Employee existing : employees) {
            if (existing.getEmployeeId().equals(employee.getEmployeeId())
                    || existing.getUsername().equals(employee.getUsername())) {
                throw new BusinessException(BusinessCode.DUPLICATE_ACCOUNT);
            }
        }
        reserveId(IdGenerator.Category.EMPLOYEE, employee.getEmployeeId());
        employees.add(employee);
    }

    public synchronized void addShift(Shift shift) {
        if (shift == null) {
            throw new IllegalArgumentException("Shift is required");
        }
        if (shift.getShiftId() != null) {
            for (Shift existing : shifts) {
                if (shift.getShiftId().equals(existing.getShiftId())) {
                    throw new BusinessException(BusinessCode.INTEGRATION_FAILURE);
                }
                if (!existing.isClosed() && !shift.isClosed()
                        && shift.getEmployeeId().equals(existing.getEmployeeId())) {
                    throw new BusinessException(BusinessCode.SHIFT_OPEN);
                }
            }
            reserveId(IdGenerator.Category.SHIFT, shift.getShiftId());
        }
        shifts.add(shift);
    }

    public synchronized void replaceShift(Shift previous, Shift replacement) {
        shifts.set(shifts.indexOf(previous), replacement);
    }

    public synchronized void addAuditLog(AuditLog auditLog) {
        addToList(auditLogs, auditLog);
        if (auditLog.getLogId() != null) {
            reserveId(IdGenerator.Category.AUDIT_LOG, auditLog.getLogId());
        }
    }

    public synchronized void log(Employee actor, AuditLog.Action action, String entityId) {
        String id = Integer.toString(nextId(IdGenerator.Category.AUDIT_LOG));
        addAuditLog(new AuditLog(id, actor.getEmployeeId(), action, entityId, LocalDateTime.now()));
    }


// ==================== PRODUCTS & INVENTORY ====================

    public void addProduct(Product product) {
        addToList(products, product);
        reserveId(IdGenerator.Category.PRODUCT, product.getProductId());
    }

    public void addCategory(Category category) {
        addToList(categories, category);
    }

    public void addRecipe(Recipe recipe) {
        addToList(recipes, recipe);
    }

    public void addStockItem(StockItem stockItem) {
        addToList(stockItems, stockItem);
    }

    public void addBatch(StockBatch batch) {
        addToList(batches, batch);
        reserveId(IdGenerator.Category.STOCK_BATCH, batch.getBatchId());
    }

    public void addStockMovement(StockMovement movement) {
        addToList(stockMovements, movement);
        reserveId(IdGenerator.Category.STOCK_MOVEMENT, movement.getMovementId());
    }

    public void addSupplier(Supplier supplier) {
        addToList(suppliers, supplier);
        reserveId(IdGenerator.Category.SUPPLIER, supplier.getSupplierId());
    }


// ==================== ORDERS & TRANSACTIONS ====================

    public void addTransaction(Transaction transaction) {
        addToList(transactions, transaction);
        reserveId(IdGenerator.Category.TRANSACTION, transaction.getTransactionId());
        if (transaction instanceof Sale sale) {
            for (var line : sale.getItems()) {
                reserveId(IdGenerator.Category.TRANSACTION_LINE, line.getSaleLineId());
            }
        }
    }

    public void addOrder(Order order) {
        addToList(orders, order);
        reserveId(IdGenerator.Category.ORDER, order.getOrderId());
    }

    public void addKitchenTicket(KitchenTicket ticket) {
        addToList(kitchenTickets, ticket);
        reserveId(IdGenerator.Category.KITCHEN_TICKET, ticket.getTicketId());
    }

    public void addDiscount(DiscountPolicy discount) {
        addToList(discounts, discount);
    }

    public void addReceipt(Receipt receipt) {
        addToList(receipts, receipt);
        reserveId(IdGenerator.Category.RECEIPT, receipt.getReceiptNumber());
    }


// ==================== CUSTOMERS & LOYALTY ====================

    public void addCustomer(Customer customer) {
        addToList(customers, customer);
        reserveId(IdGenerator.Category.CUSTOMER, customer.getCustomerId());
    }


    public void addLoyaltyAccount(LoyaltyAccount account) {
        addToList(loyaltyAccounts, account);
    }

    public void addLoyaltyMovement(LoyaltyMovement movement) {
        addToList(loyaltyMovements, movement);
        reserveId(IdGenerator.Category.LOYALTY_MOVEMENT, movement.getMovementId());
    }


    // ==================== SYSTEM COUNTERS ====================

    /** Entity IDs are independent of the daily display numbers below. */
    public synchronized int nextId(IdGenerator.Category category) {
        if (category == IdGenerator.Category.SHIFT) {
            // Older stores could post sales and returns without storing the shift itself.
            // Reserve their IDs here so reading a legacy snapshot leaves its counters unchanged.
            int highest = 0;
            for (Transaction transaction : transactions)
                highest = Math.max(highest, postedShiftId(transaction));
            if (highest > 0) reserveId(category, highest);
        }
        return idGenerator.nextId(category);
    }

    private static int postedShiftId(Transaction transaction) {
        if (transaction instanceof Sale sale) return sale.getShiftId();
        if (transaction instanceof Return refund) return refund.getShiftId();
        return 0;
    }

    public synchronized Map<IdGenerator.Category, Integer> getIdCounters() {
        return idGenerator.snapshot();
    }

    /**
     * Moves the counters past every ID a command's own generator issued, so IDs that never
     * become a saved record (order lines, requests) are not handed out twice.
     */
    public synchronized void reserveIds(Map<IdGenerator.Category, Integer> issued) {
        for (var entry : issued.entrySet()) reserveId(entry.getKey(), entry.getValue());
    }

    private void reserveId(IdGenerator.Category category, String text) {
        // Opaque keys such as "SKU-42" have no agreed integer mapping.
        if (!text.matches("[0-9]+")) return;
        try {
            reserveId(category, Integer.parseInt(text));
        } catch (NumberFormatException outOfRange) {
            // An ID larger than Integer.MAX_VALUE cannot collide with a generated int.
        }
    }

    private synchronized void reserveId(IdGenerator.Category category, int id) {
        // Imported records may be newer than the saved counters. Never move backwards.
        Map<IdGenerator.Category, Integer> current = idGenerator.snapshot();
        if (id <= current.getOrDefault(category, 0)) return;
        var updated = new EnumMap<IdGenerator.Category, Integer>(IdGenerator.Category.class);
        updated.putAll(current);
        updated.put(category, id);
        idGenerator = new IdGenerator(updated);
    }

    public int nextOrderNumber(String date) {

        if (date == null || date.isBlank()) {
            throw new IllegalArgumentException("Invalid date");
        }

        int current = orderCounters.getOrDefault(date, 0);

        int next = current + 1;

        orderCounters.put(date, next);

        return next;
    }

    public int nextReceiptNumber(String date) {

        if (date == null || date.isBlank()) {
            throw new IllegalArgumentException("Invalid date");
        }

        int current = receiptCounters.getOrDefault(date, 0);

        int next = current + 1;

        receiptCounters.put(date, next);

        return next;
    }

    // ==================== VERSION MANAGEMENT ====================

    void incrementVersion() {
        version = Math.incrementExact(version);
    }

    static AppState restoreCounters(long version, Map<IdGenerator.Category, Integer> ids,
                                    Map<String, Integer> orders, Map<String, Integer> receipts) {
        if (version < 0) throw new IllegalArgumentException("Invalid version");
        AppState state = new AppState(ids);
        state.version = version;
        state.orderCounters.putAll(orders);
        state.receiptCounters.putAll(receipts);
        return state;
    }

    // ==================== VALIDATION ====================

    /** Checks keys, compatible parent links, quantities and recorded balances. */
    public boolean validateReferences() {
        return hasValidStaff()
                && hasUniqueRecordIds()
                && hasValidInventory()
                && hasValidOrderLinks()
                && hasValidTransactions();
    }

    private boolean hasValidStaff() {
        Map<String, Employee> staff = new HashMap<>();
        Set<String> usernames = new HashSet<>();
        for (Employee employee : employees) {
            if (staff.putIfAbsent(employee.getEmployeeId(), employee) != null
                    || !usernames.add(employee.getUsername())) return false;
        }
        Map<String, Shift> byId = new HashMap<>();
        Set<String> onDuty = new HashSet<>();
        for (Shift shift : shifts) {
            if (shift.getShiftId() == null) continue;
            Employee employee = staff.get(shift.getEmployeeId());
            if (employee == null || byId.putIfAbsent(shift.getShiftId(), shift) != null) return false;
            if (!shift.isClosed() && (!employee.hasPermission(Permission.PROCESS_SALE)
                    || !onDuty.add(shift.getEmployeeId()))) return false;
        }
        for (Transaction transaction : transactions) {
            Shift shift = byId.get(Integer.toString(postedShiftId(transaction)));
            if (shift != null && !shift.getEmployeeId().equals(Integer.toString(transaction.getEmployeeId())))
                return false;
        }
        Set<String> logIds = new HashSet<>();
        for (AuditLog log : auditLogs) {
            if (log.getLogId() == null) continue; // Legacy empty slots.
            if (!logIds.add(log.getLogId()) || !staff.containsKey(log.getEmployeeId())) return false;
            switch (log.getAction()) {
                case ADD, EDIT, DISABLE, SALARY, PASSWORD -> {
                    if (!staff.containsKey(log.getEntityId())) return false;
                }
                case OPEN, CLOSE -> {
                    Shift shift = byId.get(log.getEntityId());
                    if (shift == null || !shift.getEmployeeId().equals(log.getEmployeeId())) return false;
                    if (log.getAction() == AuditLog.Action.CLOSE && !shift.isClosed()) return false;
                }
                default -> { }
            }
        }
        return true;
    }

    private boolean hasUniqueRecordIds() {
        return hasUniqueIds(products, Product::getProductId)
                && hasUniqueIds(categories, Category::getCategoryId)
                && hasUniqueIds(recipes, Recipe::getRecipeId)
                && hasUniqueIds(stockItems, StockItem::getStockId)
                && hasUniqueIds(batches, StockBatch::getBatchId)
                && hasUniqueIds(stockMovements, StockMovement::getMovementId)
                && hasUniqueIds(suppliers, Supplier::getSupplierId)
                && hasUniqueIds(transactions, Transaction::getTransactionId)
                && hasUniqueIds(orders, Order::getOrderId)
                && hasUniqueIds(kitchenTickets, KitchenTicket::getTicketId)
                && hasUniqueIds(discounts, DiscountPolicy::getPolicyId)
                && hasUniqueIds(receipts, Receipt::getReceiptNumber)
                && hasUniqueIds(customers, Customer::getCustomerId)
                && hasUniqueIds(loyaltyAccounts, LoyaltyAccount::getCustomerId)
                && hasUniqueIds(loyaltyMovements, LoyaltyMovement::getMovementId);
    }

    private static <T, ID> boolean hasUniqueIds(List<T> records, Function<T, ID> getId) {
        Set<ID> seen = new HashSet<>();
        for (T record : records) {
            if (!seen.add(getId.apply(record))) {
                return false;
            }
        }

        return true;
    }

    private static <T, ID> Set<ID> collectIds(List<T> records, Function<T, ID> getId) {
        Set<ID> ids = new HashSet<>();
        for (T record : records) {
            ids.add(getId.apply(record));
        }
        return ids;
    }

    private boolean hasValidInventory() {
        Set<String> categoryIds = collectIds(categories, Category::getCategoryId);
        Map<String, MeasurementUnit> units = new HashMap<>();
        for (StockItem stock : stockItems) {
            if (stock.getReorderLevel().signum() < 0
                    || stock.getReorderLevel().compareTo(stock.getTargetLevel()) > 0) return false;
            units.put(stock.getStockId(), stock.getBaseUnit());
        }
        Set<String> stockIds = units.keySet();
        Set<String> recipeIds = collectIds(recipes, Recipe::getRecipeId);

        for (Product product : products) {
            if (!categoryIds.contains(product.getCategoryId())) return false;
            if (product.getStockId() != null && !stockIds.contains(product.getStockId())) return false;
            if (product instanceof MenuItem menu && !hasValidMenuLinks(menu, recipeIds, units)) {
                return false;
            }
        }
        for (Recipe recipe : recipes) {
            if (!hasValidIngredients(recipe, units)) return false;
        }
        return hasBalancedBatches(units);
    }

    private boolean hasBalancedBatches(Map<String, MeasurementUnit> units) {
        Map<String, StockBatch> byId = new HashMap<>();
        for (StockBatch batch : batches) {
            MeasurementUnit unit = units.get(batch.getStockId());
            BigDecimal initial = batch.getInitialQuantity();
            BigDecimal remaining = batch.getRemainingQuantity();
            if (unit == null || initial.signum() <= 0 || remaining.signum() < 0
                    || remaining.compareTo(initial) > 0 || batch.getUnitCost().signum() < 0
                    || !fitsUnit(initial, unit) || !fitsUnit(remaining, unit)) return false;
            byId.put(batch.getBatchId(), batch);
        }
        Map<String, BigDecimal> totals = new HashMap<>();
        Set<String> batchesWithLedger = new HashSet<>();
        for (StockMovement movement : stockMovements) {
            StockBatch batch = byId.get(movement.getBatchId());
            BigDecimal change = movement.getQuantityChange();
            if (batch == null || !fitsUnit(change, units.get(batch.getStockId()))) return false;
            boolean validSign = switch (movement.getType()) {
                case PURCHASE, RETURN -> change.signum() > 0;
                case SALE, WASTE -> change.signum() < 0;
                case ADJUSTMENT -> change.signum() != 0;
            };
            if (!validSign) return false;
            // Deliveries and stock counts record the lot's full ledger. Sales and refunds
            // alone only move stock away from, and back towards, the initial quantity.
            if (movement.getType() != MovementType.SALE && movement.getType() != MovementType.RETURN)
                batchesWithLedger.add(batch.getBatchId());
            totals.merge(batch.getBatchId(), change, BigDecimal::add);
        }
        for (StockBatch batch : batches) {
            // Lots loaded without a delivery have no opening movement, so their
            // changes start from the batch's initial quantity.
            BigDecimal expected = totals.getOrDefault(batch.getBatchId(), BigDecimal.ZERO);
            if (!batchesWithLedger.contains(batch.getBatchId())) expected = batch.getInitialQuantity().add(expected);
            if (expected.compareTo(batch.getRemainingQuantity()) != 0) return false;
        }
        return true;
    }

    private static boolean fitsUnit(BigDecimal quantity, MeasurementUnit unit) {
        return unit != MeasurementUnit.PIECE || quantity.stripTrailingZeros().scale() <= 0;
    }

    private static boolean hasValidIngredients(Recipe recipe, Map<String, MeasurementUnit> units) {
        for (var ingredient : recipe.getIngredients()) {
            MeasurementUnit unit = units.get(ingredient.getStockId());
            BigDecimal required = ingredient.getRequiredQuantity();
            if (unit == null || required.signum() <= 0 || !fitsUnit(required, unit)) return false;
        }
        return true;
    }

    private static boolean hasValidMenuLinks(MenuItem menu, Set<String> recipeIds, Map<String, MeasurementUnit> units) {
        for (var variant : menu.getAvailableVariants()) {
            Recipe copy = variant.getRecipe();
            if (!recipeIds.contains(copy.getRecipeId()) || !hasValidIngredients(copy, units)) return false;
        }
        for (var group : menu.getOptionGroups()) {
            for (var option : group.getOptions()) {
                for (var adjustment : option.getAdjustments()) {
                    MeasurementUnit unit = units.get(adjustment.getStockId());
                    if (unit == null || !fitsUnit(adjustment.getQuantityDelta(), unit)) return false;
                }
            }
        }
        return true;
    }

    private boolean hasValidOrderLinks() {
        Map<String, Product> catalog = new HashMap<>();
        for (Product product : products) catalog.put(product.getProductId(), product);
        Set<Integer> policyIds = collectIds(discounts, DiscountPolicy::getPolicyId);
        Set<Integer> orderIds = collectIds(orders, Order::getOrderId);
        for (Order order : orders) {
            int policyId = order.getDiscountPolicyId();
            if (policyId != 0 && !policyIds.contains(policyId)) return false;
            for (var item : order.getItems()) {
                Product product = catalog.get(item.getProduct().getProductId());
                if (product == null || !product.validateQuantity(item.getQuantity())) return false;
            }
        }
        for (KitchenTicket ticket : kitchenTickets) {
            if (!orderIds.contains(ticket.getOrderId())) return false;
        }
        return true;
    }

    private boolean hasValidTransactions() {
        Set<Integer> customerIds = collectIds(customers, Customer::getCustomerId);
        Set<Integer> accountIds = collectIds(loyaltyAccounts, LoyaltyAccount::getCustomerId);
        if (!customerIds.containsAll(accountIds)) return false;

        // Index sales first so returns can appear before their sale in a saved file.
        Map<Integer, Sale> sales = new HashMap<>();
        List<Return> refunds = new ArrayList<>();
        for (Transaction transaction : transactions) {
            if (transaction instanceof Sale sale) {
                // A zero customer ID represents a guest.
                if (sale.getCustomerId() != 0 && !customerIds.contains(sale.getCustomerId())) return false;
                sales.put(sale.getTransactionId(), sale);
            } else if (transaction instanceof Return refund) {
                refunds.add(refund);
            } else if (!hasValidStockLinks(transaction)) {
                return false;
            }
        }
        for (Receipt receipt : receipts) {
            Sale sale = sales.get(receipt.getSaleId());
            if (sale == null || receipt.getSubtotal().compareTo(sale.getGrossAmount()) != 0
                    || receipt.getDiscount().compareTo(sale.getDiscount()) != 0
                    || receipt.getTax().compareTo(sale.getTaxAmount()) != 0
                    || receipt.getTotal().compareTo(sale.getTotal()) != 0) return false;
        }
        return SaleOrderValidator.validate(orders, sales.values(), customerIds)
                && hasValidLoyaltyBalances(accountIds, sales, refunds)
                && RefundValidator.validate(sales, refunds);
    }

    /** Purchases name a saved supplier and stock items; adjustments name a saved lot. */
    private boolean hasValidStockLinks(Transaction transaction) {
        Set<String> stockIds = collectIds(stockItems, StockItem::getStockId);
        if (transaction instanceof Purchase purchase) {
            if (!collectIds(suppliers, Supplier::getSupplierId).contains(purchase.getSupplierId())) return false;
            for (var line : purchase.getItems()) {
                if (!stockIds.contains(line.getStockId())) return false;
            }
        } else if (transaction instanceof StockAdjustment adjustment) {
            boolean lotFound = false;
            for (StockBatch batch : batches) {
                if (batch.getBatchId().equals(adjustment.getBatchId())
                        && batch.getStockId().equals(adjustment.getStockId())) lotFound = true;
            }
            return lotFound;
        }
        return true;
    }

    private boolean hasValidLoyaltyBalances(Set<Integer> accountIds, Map<Integer, Sale> sales, List<Return> refunds) {
        Map<Integer, Integer> owners = new HashMap<>();
        for (Sale sale : sales.values()) owners.put(sale.getTransactionId(), sale.getCustomerId());
        for (Return refund : refunds) {
            Sale original = sales.get(refund.getOriginalSaleId());
            if (original == null) return false;
            owners.put(refund.getTransactionId(), original.getCustomerId());
        }
        Map<Integer, Long> balances = new HashMap<>();
        for (LoyaltyMovement movement : loyaltyMovements) {
            int customerId = movement.getCustomerId();
            if (!accountIds.contains(customerId) || owners.getOrDefault(movement.getTransactionId(), 0) != customerId) {
                return false;
            }
            balances.merge(customerId, (long) movement.getPointsChange(), Long::sum);
        }
        for (LoyaltyAccount account : loyaltyAccounts) {
            long expected = balances.getOrDefault(account.getCustomerId(), 0L);
            if (expected < 0 || expected != account.getPointsBalance()) return false;
        }
        return true;
    }
}
