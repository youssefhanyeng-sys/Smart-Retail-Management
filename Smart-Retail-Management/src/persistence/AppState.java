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
}
