package persistence;

import Setup.CoffeeShop;
import Shifts.AuditLog;
import Shifts.Shift;
import customer_loyalty.Customer;
import customer_loyalty.LoyaltyAccount;
import customer_loyalty.LoyaltyMovement;
import discount.DiscountPolicy;
import discount.DiscountType;
import inventory.MeasurementUnit;
import inventory.MovementType;
import inventory.StockBatch;
import inventory.StockItem;
import inventory.StockMovement;
import kitchen.KitchenTicket;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.SelectedOption;
import payment.CashPayment;
import product.Category;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Recipe;
import product.RecipeItem;
import product.UnitProduct;
import product.WeightedProduct;
import receipt.Receipt;
import supplier.Supplier;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.TEN;
import static java.math.BigDecimal.ZERO;

/** Same package to exercise the coordinator's package-private version operation. */
public class AppStateSnapshotTest {
    private static final LocalDate DAY = LocalDate.of(2025, 1, 1);
    private static final LocalDateTime TIME = DAY.atStartOfDay();

    public static void main(String[] args) {
        entityCounters();
        countersAndLists();
        inventoryAndDrafts();
        historicalOrder();
        System.out.println("Snapshot checks passed");
    }

    private static void entityCounters() {
        var customer = IdGenerator.Category.CUSTOMER;
        var order = IdGenerator.Category.ORDER;
        AppState original = new AppState();
        for (var category : IdGenerator.Category.values()) {
            check(original.nextId(category) == 1, "Independent sequence for " + category);
        }
        original.nextId(order);
        var saved = original.getIdCounters();
        AppState copy = original.createSnapshot();
        check(copy.getIdCounters().equals(saved), "Snapshot retains all entity counters");
        check(copy.nextId(order) == 3 && original.nextId(order) == 3, "Snapshot advances independently");
        check(original.nextId(customer) == 2 && copy.nextId(customer) == 2, "Source advances independently");
        check(saved.get(order) == 2, "Exported counters are stable");
        try {
            saved.put(order, 99);
            throw new AssertionError("Exported counters must be immutable");
        } catch (UnsupportedOperationException expected) {
            // No caller can reset a live sequence through the saved map.
        }
        AppState restored = new AppState(saved);
        check(restored.nextId(order) == 3, "Resume from last issued ID");
        check(restored.nextOrderNumber("day") == 1 && restored.nextReceiptNumber("day") == 1,
                "Daily numbers are independent of entity counters");
        restored.addCustomer(new Customer(301, "Andrew", "01012345678"));
        restored.addCustomer(Customer.guest("Guest"));
        restored.addOrder(new Order(7, 999, "Guest", 1, OrderType.TAKEAWAY, ZERO));
        AppState imported = restored.createSnapshot();
        check(imported.nextId(customer) == 302, "Imported customer advances stale counter");
        check(imported.nextId(order) == 8, "Order sequence uses the permanent ID");
        check(new AppState(Map.of(order, 30)).nextId(order) == 31, "Sparse counters accepted");
        AppState ahead = new AppState(Map.of(customer, 400));
        ahead.addCustomer(new Customer(301, "Andrew", "01012345678"));
        check(ahead.nextId(customer) == 401, "Older records never lower a counter");
    }

    private static void countersAndLists() {
        AppState original = new AppState();
        check(original.createSnapshot().getCoffeeShop() == null, "Unconfigured shop");
        original.setCoffeeShop(new CoffeeShop());
        original.addShift(new Shift());
        original.addAuditLog(new AuditLog());
        original.incrementVersion();
        original.nextOrderNumber("day");
        original.nextReceiptNumber("day");
        original.nextReceiptNumber("day");
        AppState copy = original.createSnapshot();
        check(copy.getCoffeeShop() != original.getCoffeeShop(), "Shop copied");
        check(copy.getShifts().get(0) != original.getShifts().get(0), "Shift copied");
        check(copy.getAuditLogs().get(0) != original.getAuditLogs().get(0), "Log copied");
        check(copy.getVersion() == 1, "Preserve version");
        copy.incrementVersion();
        check(original.getVersion() == 1 && copy.getVersion() == 2, "Independent versions");
        check(copy.nextOrderNumber("day") == 2 && original.nextOrderNumber("day") == 2, "Order counters");
        check(original.nextReceiptNumber("day") == 3 && copy.nextReceiptNumber("day") == 3, "Receipt counters");
        copy.addCustomer(Customer.guest("Visitor"));
        check(original.getCustomers().isEmpty(), "Independent collections");
        check(copy.createSnapshot().getCustomers().get(0).isGuest(), "Guest copied without prompting");
    }

    private static void inventoryAndDrafts() {
        AppState original = new AppState();
        original.addCategory(new Category("C", "Coffee", ""));
        original.addStockItem(new StockItem("S", "Beans", MeasurementUnit.GRAM, ZERO, TEN, false));
        StockBatch batch = new StockBatch("B", "S", null, TEN, ONE, DAY, null);
        batch.deduct(ONE);
        original.addBatch(batch);
        original.addStockMovement(new StockMovement("M", "B", null, null, "E",
                MovementType.PURCHASE, TEN, ONE, TIME, "Delivery"));
        original.addStockMovement(new StockMovement("W", "B", null, null, "E",
                MovementType.WASTE, ONE.negate(), ONE, TIME, "Spill"));
        original.addSupplier(new Supplier("V", "Roaster", "", "", "", "", "Old"));
        UnitProduct bag = new UnitProduct("P", "SKU", "Bag", "", "C", TEN, null, "S");
        original.addProduct(bag);
        original.addProduct(new WeightedProduct("W", "KG", "Beans", "", "C", TEN, null, "S",
                MeasurementUnit.KILOGRAM));
        Order draft = new Order(1, 1, "Guest", 1, OrderType.TAKEAWAY, ZERO);
        draft.addItem(new OrderItem(1, bag, ONE, ""));
        original.addOrder(draft);
        AppState copy = original.createSnapshot();
        check(original.validateReferences() && copy.validateReferences(), "Stock reconciles after copy");
        check(copy.getProducts().get(1) instanceof WeightedProduct w
                && w.getSellingUnit() == MeasurementUnit.KILOGRAM, "Weighted product subtype");
        copy.getBatches().get(0).restore(ONE);
        check(batch.getRemainingQuantity().compareTo(TEN.subtract(ONE)) == 0, "Batch isolated");
        copy.getStockItems().get(0).setName("Changed");
        check(original.getStockItems().get(0).getName().equals("Beans"), "Stock isolated");
        original.getSuppliers().get(0).setNotes("New");
        check(copy.getSuppliers().get(0).getNotes().equals("Old"), "Supplier isolated");
        copy.getCategories().get(0).deactivate();
        check(original.getCategories().get(0).isActive(), "Category isolated");
        copy.getOrders().get(0).updateQuantity(1, TEN);
        check(draft.calculateTotal().compareTo(TEN) == 0, "Draft line quantity isolated");
        bag.setPrice(ONE);
        check(copy.getOrders().get(0).getItems().get(0).calculateCurrentUnitPrice().compareTo(TEN) == 0,
                "Source change cannot reach copied order");
    }

    static AppState historicalFixture() {
        AppState original = new AppState();
        original.addCategory(new Category("C", "Coffee", ""));
        original.addStockItem(new StockItem("S", "Beans", MeasurementUnit.GRAM, ZERO, TEN, false));
        Recipe recipe = new Recipe("R", "Coffee");
        recipe.addIngredient(new RecipeItem("S", ONE));
        original.addRecipe(recipe);
        MenuItem menu = new MenuItem("1", "COF", "Coffee", "", "C", TEN, null, 3);
        DrinkVariant variant = new DrinkVariant("V", "Small", TEN, recipe);
        DrinkOption option = new DrinkOption("X", "Extra", ONE, 1, List.of());
        menu.addVariant(variant);
        menu.addOptionGroup(new OptionGroup("G", "Extras", 0, 1, false, List.of(option)));
        original.addProduct(menu);
        original.addDiscount(new DiscountPolicy(1, "Offer", DiscountType.FIXED_AMOUNT, ONE, ZERO,
                DAY, DAY.plusYears(5), false, true));
        Order order = new Order(1, 1, "Andrew", 1, OrderType.TAKEAWAY, ZERO);
        order.setCustomerId(301);
        order.setCustomerNotes("No sugar");
        OrderItem line = new OrderItem(1, menu, ONE, "Hot");
        line.selectVariant(variant);
        line.addOption(new SelectedOption(option, 1));
        order.addItem(line);
        order.recordValidatedDiscount(1, 2, ONE, 0);
        for (OrderStatus status : List.of(OrderStatus.PAID, OrderStatus.PREPARING,
                OrderStatus.READY, OrderStatus.COMPLETED)) order.changeStatus(status);
        original.addOrder(order);
        KitchenTicket ticket = new KitchenTicket(1, 1, 1, "Andrew", 0, TIME);
        ticket.assignBarista(2);
        ticket.startPreparation();
        ticket.markReady();
        original.addKitchenTicket(ticket);
        SaleItem sold = new SaleItem(1, 1, "Coffee", "Small", "Extra", ONE, TEN.add(ONE), ONE, ZERO, ZERO);
        Sale sale = new Sale(1, 1, TIME, 1, 301, 1, List.of(sold), new CashPayment(TEN).pay(TEN));
        original.addTransaction(sale);
        original.addReceipt(new Receipt(1, sale, 1, "Andrew", "Joe", "Shop", "", "EGP", TIME));
        original.addCustomer(new Customer(301, "Andrew", "01012345678"));
        LoyaltyAccount account = new LoyaltyAccount(301, DAY);
        account.addPoints(5);
        account.updateTier(new BigDecimal("1600"));
        original.addLoyaltyAccount(account);
        original.addLoyaltyMovement(new LoyaltyMovement(1, 301, 1, 5, "Earn", TIME));
        variant.setPrice(ONE);
        variant.deactivate();
        option.setAvailable(false);
        menu.deactivate();
        return original;
    }

    private static void historicalOrder() {
        AppState original = historicalFixture();
        Order order = original.getOrders().get(0);
        MenuItem menu = (MenuItem) original.getProducts().get(0);
        DrinkVariant variant = menu.findVariant("V");
        DrinkOption option = menu.getOptionGroups().get(0).getOptions().get(0);
        Recipe recipe = original.getRecipes().get(0);
        KitchenTicket ticket = original.getKitchenTickets().get(0);
        LoyaltyAccount account = original.getLoyaltyAccounts().get(0);
        AppState copy = original.createSnapshot();
        check(original.validateReferences() && copy.validateReferences(), "Historical graph remains valid");
        for (var category : List.of(IdGenerator.Category.TRANSACTION, IdGenerator.Category.TRANSACTION_LINE,
                IdGenerator.Category.PRODUCT, IdGenerator.Category.RECEIPT, IdGenerator.Category.LOYALTY_MOVEMENT)) {
            check(copy.nextId(category) == 2, "Imported record reserves " + category);
        }
        Order saved = copy.getOrders().get(0);
        OrderItem savedLine = saved.getItems().get(0);
        MenuItem copiedMenu = (MenuItem) copy.getProducts().get(0);
        check(saved != order && saved.getStatus() == OrderStatus.COMPLETED, "No checkout replay");
        check(saved.getOrderId() == 1 && saved.getCustomerId() == 301 && saved.getCashierId() == 1
                && saved.getDiscountPolicyId() == 1 && saved.getDiscountApproverId() == 2
                && saved.getTableSessionId() == 0 && savedLine.getLineId() == 1, "Numeric order links");
        check(saved.getCreatedAt().equals(order.getCreatedAt()) && saved.getPaidAt().equals(order.getPaidAt())
                && saved.getCompletedAt().equals(order.getCompletedAt()), "Exact order timestamps");
        check(saved.getCustomerNotes().equals("No sugar") && savedLine.getSpecialInstructions().equals("Hot"),
                "Notes and instructions");
        check(saved.calculateTotal().compareTo(TEN) == 0 && saved.getApprovedDiscount().equals(ONE),
                "Historical price and discount");
        check(copiedMenu != menu && savedLine.getProduct() == copiedMenu && !copiedMenu.isActive(),
                "Line references copied menu");
        check(savedLine.getSelectedVariant() == copiedMenu.findVariant("V")
                && savedLine.getSelectedVariant() != variant && !savedLine.getSelectedVariant().isAvailable(),
                "Retired variant retained and rebound");
        DrinkOption savedOption = savedLine.getOptions().get(0).getOption();
        check(savedOption != option && savedOption == copiedMenu.getOptionGroups().get(0).getOptions().get(0)
                && !savedOption.isAvailable(), "Unavailable option retained and rebound");
        AppState next = copy.createSnapshot();
        savedOption.setAvailable(true);
        copiedMenu.findVariant("V").setPrice(TEN);
        check(!option.isAvailable() && variant.getPrice().equals(ONE), "Nested catalog edits isolated");
        OrderItem nextLine = next.getOrders().get(0).getItems().get(0);
        check(nextLine.getProduct() == next.getProducts().get(0)
                && nextLine.getSelectedVariant().getPrice().equals(ONE)
                && !nextLine.getOptions().get(0).getOption().isAvailable(), "Second snapshot isolated");
        copy.getRecipes().get(0).removeIngredient("S");
        check(!recipe.isEmpty(), "Recipe ingredients isolated");
        copy.getDiscounts().get(0).deactivate();
        check(original.getDiscounts().get(0).isActive(), "Discount isolated");
        KitchenTicket copiedTicket = copy.getKitchenTickets().get(0);
        check(copiedTicket.getOrderId() == saved.getOrderId() && copiedTicket.getAssignedBaristaId() == 2
                && copiedTicket.getTableNumber() == 0, "Numeric kitchen links");
        check(copiedTicket.getStartedAt().equals(ticket.getStartedAt())
                && copiedTicket.getReadyAt().equals(ticket.getReadyAt()), "Exact kitchen timestamps");
        copiedTicket.markCompleted();
        check(ticket.getStatus() == OrderStatus.READY, "Ticket state isolated");
        check(copy.getLoyaltyAccounts().get(0).getTier() == account.getTier(), "Tier preserved");
        copy.getLoyaltyAccounts().get(0).redeemPoints(1);
        copy.getCustomers().get(0).updateName("Other");
        check(account.getPointsBalance() == 5 && original.getCustomers().get(0).getFullName().equals("Andrew"),
                "Customer and points isolated");
        check(copy.getReceipts().get(0).formatReceipt().equals(original.getReceipts().get(0).formatReceipt()),
                "Receipt preserved");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
