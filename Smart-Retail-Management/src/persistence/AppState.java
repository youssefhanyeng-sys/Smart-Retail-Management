package persistence;

import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;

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

    // Customers, Loyalty and Tables
    private List<Customer> customers;
    private List<DiningTable> tables;
    private List<TableSession> tableSessions;
    private List<LoyaltyAccount> loyaltyAccounts;
    private List<LoyaltyMovement> loyaltyMovements;

    // Notifications
    private List<Notification> notifications;

    // System Management
    private Map<String, Integer> orderCounters;
    private Map<String, Integer> receiptCounters;
    private long version;

    public AppState() {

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

        // Customers, Loyalty and Tables
        customers = new ArrayList<>();
        tables = new ArrayList<>();
        tableSessions = new ArrayList<>();
        loyaltyAccounts = new ArrayList<>();
        loyaltyMovements = new ArrayList<>();

        // Notifications
        notifications = new ArrayList<>();

        // System Management
        orderCounters = new HashMap<>();
        receiptCounters = new HashMap<>();
        version = 0L;
    }

    public long getVersion() {
        return version;
    }

    // ==================== BUSINESS & EMPLOYEES ====================

    public CoffeeShop getCoffeeShop() {
        return coffeeShop;
    }

    public List<Employee> getEmployees() {
        return List.copyOf(employees);
    }

    public List<Shift> getShifts() {
        return List.copyOf(shifts);
    }

    public List<AuditLog> getAuditLogs() {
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

    public List<DiningTable> getTables() {
        return List.copyOf(tables);
    }

    public List<TableSession> getTableSessions() {
        return List.copyOf(tableSessions);
    }

    public List<LoyaltyAccount> getLoyaltyAccounts() {
        return List.copyOf(loyaltyAccounts);
    }

    public List<LoyaltyMovement> getLoyaltyMovements() {
        return List.copyOf(loyaltyMovements);
    }


// ==================== NOTIFICATIONS ====================

    public List<Notification> getNotifications() {
        return List.copyOf(notifications);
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

    public void setCoffeeShop(CoffeeShop coffeeShop) {

        if (coffeeShop == null) {
            throw new IllegalArgumentException("Coffee shop cannot be null");
        }

        this.coffeeShop = coffeeShop;
    }

    public void addEmployee(Employee employee) {
        addToList(employees, employee);
    }

    public void addShift(Shift shift) {
        addToList(shifts, shift);
    }

    public void addAuditLog(AuditLog auditLog) {
        addToList(auditLogs, auditLog);
    }


// ==================== PRODUCTS & INVENTORY ====================

    public void addProduct(Product product) {
        addToList(products, product);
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
    }

    public void addStockMovement(StockMovement movement) {
        addToList(stockMovements, movement);
    }

    public void addSupplier(Supplier supplier) {
        addToList(suppliers, supplier);
    }


// ==================== ORDERS & TRANSACTIONS ====================

    public void addTransaction(Transaction transaction) {
        addToList(transactions, transaction);
    }

    public void addOrder(Order order) {
        addToList(orders, order);
    }

    public void addKitchenTicket(KitchenTicket ticket) {
        addToList(kitchenTickets, ticket);
    }

    public void addDiscount(DiscountPolicy discount) {
        addToList(discounts, discount);
    }

    public void addReceipt(Receipt receipt) {
        addToList(receipts, receipt);
    }


// ==================== CUSTOMERS & LOYALTY ====================

    public void addCustomer(Customer customer) {
        addToList(customers, customer);
    }

    public void addTable(DiningTable table) {
        addToList(tables, table);
    }

    public void addTableSession(TableSession session) {
        addToList(tableSessions, session);
    }

    public void addLoyaltyAccount(LoyaltyAccount account) {
        addToList(loyaltyAccounts, account);
    }

    public void addLoyaltyMovement(LoyaltyMovement movement) {
        addToList(loyaltyMovements, movement);
    }


// ==================== NOTIFICATIONS ====================

    public void addNotification(Notification notification) {
        addToList(notifications, notification);
    }

    // ==================== SYSTEM COUNTERS ====================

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
}

