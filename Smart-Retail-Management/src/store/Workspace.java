package store;

import Setup.CoffeeShop;
import Setup.StoreSettings;
import Shifts.Shift;
import authentication_and_security.Employee;
import authentication_and_security.Owner;
import authentication_and_security.Permission;
import authentication_and_security.PermissionCheck;
import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import discount.DiscountPolicy;
import discount.DiscountService;
import expense_transaction_queries.ExpenseManager;
import inventory.InventoryManager;
import inventory.StockBatch;
import inventory.StockItem;
import inventory.StockMovement;
import kitchen.KitchenService;
import kitchen.KitchenTicket;
import order.MenuService;
import order.Order;
import order.POSService;
import persistence.AppState;
import product.DrinkVariant;
import product.MenuItem;
import product.Product;
import receipt.ReceiptService;
import supplier.SupplierManager;
import transaction.Transaction;
import transaction.purchase.PurchaseService;
import transaction.returns.Return;
import transaction.returns.ReturnService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Every team service, wired to one AppState for one command.
 *
 * <p>The rule for the whole project: the AppState given to a command is the only place
 * records live. Services that keep records (customers, loyalty, suppliers, purchases,
 * expenses) read and write it directly. Inventory and the kitchen queue keep working
 * copies for their planning rules, so {@link #writeBack()} copies their new lots,
 * movements and tickets into the AppState before the command returns. Nothing a
 * service creates can be lost on save.</p>
 *
 * <p>Build one inside {@code StateCoordinator.update} and drop it afterwards.</p>
 */
final class Workspace {
    final AppState data;
    final Employee actor;
    final Clock clock;
    final IdGenerator ids;
    final String currency;
    final String storeName;
    final String address;

    final InventoryManager inventory;
    final MenuService menu;
    final KitchenService kitchen;
    final DiscountService discounts;
    final POSService pos;
    final ReturnService returns;
    final SupplierManager suppliers;
    final PurchaseService purchases;
    final ExpenseManager expenses;
    final CustomerManager customers;
    final LoyaltyService loyalty;

    /** A second person who confirmed with their own password, for approvals. */
    private Employee approver;

    Workspace(AppState data, Employee actor, Clock clock) {
        this.data = Objects.requireNonNull(data);
        this.actor = Objects.requireNonNull(actor);
        this.clock = Objects.requireNonNull(clock);
        CoffeeShop shop = data.getCoffeeShop();
        if (shop == null || shop.getSettings() == null)
            throw new IllegalStateException("Store settings are missing.");
        StoreSettings settings = shop.getSettings();
        currency = settings.getCurrency();
        storeName = shop.getName() == null || shop.getName().isBlank() ? "Smart Coffee" : shop.getName();
        address = shop.getAddress() == null ? "" : shop.getAddress();
        ids = new IdGenerator(data.getIdCounters());
        PermissionCheck allowed = new PermissionCheck() {
            @Override
            public boolean isAllowed(Employee employee, Permission permission) {
                boolean known = employee == actor || (employee != null && employee == approver);
                return known && employee.hasPermission(permission);
            }
        };

        inventory = new InventoryManager(clock, ids, allowed);
        inventory.loadState(data.getStockItems(), data.getBatches(), data.getStockMovements(),
                data.getTransactions(), data.getOrders());
        menu = new MenuService(data.getCategories(), data.getProducts(), new MenuService.StockCheck() {
            public boolean canSell(Product product) { return inventory.canSell(product); }
            public boolean canPrepare(MenuItem drink, DrinkVariant variant) {
                return inventory.canPrepare(drink, variant);
            }
        });
        kitchen = new KitchenService(ids, new KitchenService.StaffAccess() {
            @Override
            public int authorizedId(Employee employee, Permission permission) {
                return Workspace.this.authorizedId(employee, permission);
            }
        });
        discounts = new DiscountService(new DiscountService.Rules() {
            public int authorizedId(Employee employee, Permission permission) {
                return Workspace.this.authorizedId(employee, permission);
            }
            public boolean hasPermission(int employeeId, Permission permission) {
                for (Employee employee : data.getEmployees()) {
                    if (employee.isActive()
                            && LiveStore.parseId(employee.getEmployeeId()) == employeeId
                            && employee.hasPermission(permission)) {
                        return true;
                    }
                }
                return false;
            }
            public DiscountPolicy findPolicy(int policyId) {
                for (DiscountPolicy discountPolicy : data.getDiscounts()) {
                    if (discountPolicy.getPolicyId() == policyId) {
                        return discountPolicy;
                    }
                }
                return null;
            }
            public BigDecimal cashierLimit(Order order) {
                return order.calculateSubtotal().multiply(settings.getMaxCashierDiscount());
            }
        }, clock);
        customers = new CustomerManager(data, ids, clock);
        loyalty = new LoyaltyService(data, customers, ids, clock);
        pos = new POSService(new POSService.Context() {
            public POSService.Session requireCashier(Employee employee) {
                if (employee != actor || !employee.hasPermission(Permission.PROCESS_SALE))
                    throw new SecurityException("Sign in as a cashier to sell.");
                return new POSService.Session(LiveStore.parseId(employee.getEmployeeId()), openShiftId(employee),
                        employee.getFullName(), storeName, address, currency);
            }
            // The till stores the table number itself on dine-in orders.
            public int tableNumber(int tableNumber) { return tableNumber; }
            public int productNumber(String catalogId) {
                int id = LiveStore.parseId(catalogId);
                if (id <= 0) throw new IllegalArgumentException("Product " + catalogId + " needs a numeric ID.");
                return id;
            }
            public boolean activeCustomer(int customerId) {
                for (Customer customer : data.getCustomers()) {
                    if (customer.getCustomerId() == customerId && customer.getActive()) {
                        return true;
                    }
                }
                return false;
            }
            public LocalDateTime now() {
                return LocalDateTime.now(clock);
            }
        }, ids, menu, inventory, discounts, kitchen, new ReceiptService(), settings.getTaxRate().movePointRight(2));
        returns = new ReturnService(new ReturnService.Context() {
            public Sale findSale(int saleId) {
                for (Transaction t : data.getTransactions())
                    if (t instanceof Sale && ((Sale) t).getTransactionId() == saleId) {
                        Sale sale = (Sale) t;
                        return sale;
                    }
                return null;
            }
            public int authorizedId(Employee employee, Permission permission) {
                return Workspace.this.authorizedId(employee, permission);
            }
            public int currentShiftId(int employeeId) {
                for (Employee e : data.getEmployees())
                    if (LiveStore.parseId(e.getEmployeeId()) == employeeId) return openShiftId(e);
                return 0;
            }
            public boolean validReturnQuantity(SaleItem item, BigDecimal quantity) {
                return quantity.signum() > 0 && quantity.compareTo(item.getQuantity()) <= 0
                        && quantity.stripTrailingZeros().scale() <= 0;
            }
            public boolean canRestock(Sale sale, SaleItem item, BigDecimal quantity) {
                return inventory.canRestock(sale, item, quantity);
            }
            public void restoreInventory(Sale sale, Return transaction) {
                inventory.restoreInventory(sale, transaction);
            }
            public boolean mayApproveOwnRefund(Employee employee) {
                return employee instanceof Owner;
            }
            public LocalDateTime now() {
                return LocalDateTime.now(clock);
            }
        }, ids);
        List<Return> oldReturns = new ArrayList<>();
        for (Transaction transaction : data.getTransactions()) {
            if (transaction instanceof Return) {
                oldReturns.add((Return) transaction);
            }
        }
        returns.loadHistory(oldReturns);
        suppliers = new SupplierManager(data, allowed);
        purchases = new PurchaseService(data, clock, ids, allowed, inventory, suppliers);
        expenses = new ExpenseManager(data, ids, clock);
    }

    /** Records a verified second person, such as a manager approving a discount or refund. */
    void setApprover(Employee approver) {
        this.approver = approver;
    }

    int authorizedId(Employee employee, Permission permission) {
        boolean known = employee != null && (employee == actor || employee == approver);
        return known && employee.hasPermission(permission) ? LiveStore.parseId(employee.getEmployeeId()) : 0;
    }

    /** The employee's open shift, or 0 when they have none. */
    int openShiftId(Employee employee) {
        for (Shift shift : data.getShifts()) {
            if (shift.getShiftId() != null && !shift.isClosed()
                    && shift.getEmployeeId().equals(employee.getEmployeeId()))
                return LiveStore.parseId(shift.getShiftId());
        }
        return 0;
    }

    Customer customer(int customerId) {
        return customers.findById(customerId);
    }

    /**
     * Copies everything the inventory and kitchen created during this command into the
     * AppState: new lots, changed lot balances, movements, stock items and queued tickets.
     */
    void writeBack() {
        Set<String> knownItems = new HashSet<>();
        for (StockItem item : data.getStockItems()) knownItems.add(item.getStockId());
        for (StockItem item : inventory.getStockItems())
            if (knownItems.add(item.getStockId())) data.addStockItem(item);

        Map<String, StockBatch> saved = new HashMap<>();
        for (StockBatch batch : data.getBatches()) saved.put(batch.getBatchId(), batch);
        for (StockBatch current : inventory.getBatches()) {
            StockBatch stored = saved.get(current.getBatchId());
            if (stored == null) {
                data.addBatch(new StockBatch(current));
                continue;
            }
            BigDecimal change = current.getRemainingQuantity().subtract(stored.getRemainingQuantity());
            if (change.signum() > 0) stored.restore(change);
            else if (change.signum() < 0) stored.deduct(change.negate());
        }

        Set<String> savedMovements = new HashSet<>();
        for (StockMovement movement : data.getStockMovements()) savedMovements.add(movement.getMovementId());
        for (StockMovement movement : inventory.getAllMovements())
            if (savedMovements.add(movement.getMovementId())) data.addStockMovement(movement);

        Set<Integer> savedTickets = new HashSet<>();
        for (KitchenTicket ticket : data.getKitchenTickets()) savedTickets.add(ticket.getTicketId());
        for (KitchenTicket ticket : kitchen.getPendingTickets())
            if (savedTickets.add(ticket.getTicketId())) data.addKitchenTicket(ticket);

        data.reserveIds(ids.snapshot());
    }

    /** The shop's active points reward (one point's money value), or null. */
    DiscountPolicy pointsReward() {
        java.time.LocalDate today = java.time.LocalDate.now(clock);
        for (DiscountPolicy discountPolicy : data.getDiscounts()) {
            if (discountPolicy.isActive()
                    && discountPolicy.getType() == discount.DiscountType.LOYALTY_REWARD
                    && !discountPolicy.getValidFrom().isAfter(today)
                    && !discountPolicy.getValidTo().isBefore(today)) {
                return discountPolicy;
            }
        }
        return null;
    }

    /** Active discount policies a cashier can pick today. */
    List<DiscountPolicy> activePolicies() {
        List<DiscountPolicy> result = new ArrayList<>();
        for (DiscountPolicy discountPolicy : data.getDiscounts()) {
            if (discountPolicy.isActive()) {
                result.add(discountPolicy);
            }
        }
        return Collections.unmodifiableList(result);
    }
}
