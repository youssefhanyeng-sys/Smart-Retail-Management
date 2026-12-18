package pos_tests;

import authentication_and_security.Employee;
import authentication_and_security.Manager;
import inventory.InventoryManager;
import util.IdGenerator;
import java.time.Clock;
import java.time.ZoneOffset;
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
import payment.CashPayment;
import persistence.AppState;
import product.Category;
import product.Recipe;
import product.RecipeItem;
import product.MenuItem;
import product.DrinkVariant;
import product.UnitProduct;
import product.WeightedProduct;
import receipt.Receipt;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;

public class AppStateValidationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 1, 1, 12, 0);

    public static void main(String[] args) {
        AppState state = new AppState();
        check(state.validateReferences(), "Empty state");

        state.addCategory(new Category("1", "Coffee", ""));
        state.addRecipe(new Recipe("1", "Espresso"));
        state.addOrder(order(1, 1));
        state.addOrder(order(2, 2));
        check(state.validateReferences(), "IDs can repeat across collections");
        check(state.validateReferences(), "Validation can run twice");

        state.addOrder(order(1, 3));
        check(!state.validateReferences(), "Duplicate order ID with a different order number");
        check(state.getOrders().size() == 3, "Validation must preserve orders");

        AppState customers = new AppState();
        customers.addCustomer(new Customer(301, "Andrew", "01012345678"));
        customers.addCustomer(new Customer(301, "Mina", "01112345678"));
        check(!customers.validateReferences(), "Duplicate integer customer ID");

        AppState accounts = new AppState();
        accounts.addCustomer(new Customer(301, "Andrew", "01012345678"));
        LocalDate date = LocalDate.of(2026, 1, 1);
        accounts.addLoyaltyAccount(new LoyaltyAccount(301, date));
        check(accounts.validateReferences(), "One account for a customer");
        accounts.addLoyaltyAccount(new LoyaltyAccount(301, date.plusDays(1)));
        check(!accounts.validateReferences(), "Two accounts for the same customer");
        inventoryLinks();
        orderLinks();
        transactionLinks();
        loyaltyLinks();
        stockBalances();
        inventorySaleLinks();
        orderQuantities();
        refundBalances();
        saleOrderLinks();
        preparationLinks();
        System.out.println("AppState validation checks passed");
    }

    private static void inventoryLinks() {
        AppState state = new AppState();
        state.addStockMovement(new StockMovement("M", "B", null, null, "E",
                MovementType.ADJUSTMENT, ONE, ONE, NOW, "Count"));
        check(!state.validateReferences(), "Movement needs a batch");
        state.addBatch(new StockBatch("B", "S", null, ONE, ONE, NOW.toLocalDate(), null));
        check(!state.validateReferences(), "Batch needs a stock item");
        state.addStockItem(new StockItem("S", "Beans", MeasurementUnit.GRAM, ZERO, ONE, false));
        check(state.validateReferences(), "Complete stock chain");

        Recipe recipe = new Recipe("R", "Espresso");
        recipe.addIngredient(new RecipeItem("S", ONE));
        MenuItem menu = new MenuItem("P", "SKU", "Coffee", "", "C", ONE, null, 1);
        menu.addVariant(new DrinkVariant("V", "Small", ONE, recipe));
        state.addCategory(new Category("C", "Drinks", ""));
        state.addProduct(menu);
        check(!state.validateReferences(), "Available variant needs its recipe");
        state.addRecipe(recipe);
        check(state.validateReferences(), "Recipe and stock are present");
        recipe.addIngredient(new RecipeItem("unknown", ONE));
        check(!state.validateReferences(), "Ingredient needs a stock item");
        menu.addVariant(new DrinkVariant("V2", "Large", ONE, recipe));
        recipe.removeIngredient("unknown");
        check(!state.validateReferences(), "Variant copy still references missing stock");
    }

    private static void orderLinks() {
        AppState state = new AppState();
        state.addKitchenTicket(new KitchenTicket(1, 1, 1, "Guest", 0, NOW));
        check(!state.validateReferences(), "Ticket needs its order");
        Order order = order(1, 1);
        state.addOrder(order);
        check(state.validateReferences(), "Guest order with no discount");
        UnitProduct product = new UnitProduct("P", "SKU", "Cup", "", "C", ONE, null, "S");
        order.addItem(new OrderItem(1, product, ONE, ""));
        check(!state.validateReferences(), "Order line needs its product");
        state.addProduct(product);
        state.addCategory(new Category("C", "Cups", ""));
        check(!state.validateReferences(), "Linked retail stock must exist");
        state.addStockItem(new StockItem("S", "Cup", MeasurementUnit.PIECE, ZERO, ONE, false));
        check(state.validateReferences(), "Complete product link");
        product.setCategoryId("missing");
        check(!state.validateReferences(), "Product needs its category");
        product.setCategoryId("C");
        check(state.validateReferences(), "Restored category");
        order.recordValidatedDiscount(99, 0, ONE, 0);
        check(!state.validateReferences(), "Applied discount needs its policy");
    }

    private static Sale sale(int customerId) {
        return sale(10, customerId);
    }

    private static Sale sale(int transactionId, int customerId) {
        SaleItem item = new SaleItem(7, 1, "Cup", "", "", ONE, ONE, ZERO, ZERO, ZERO);
        return new Sale(transactionId, 1, NOW, 1, customerId, 1, List.of(item), new CashPayment(ONE).pay(ONE));
    }

    private static Order addPaidOrder(AppState state, int id, int customer, boolean discounted) {
        UnitProduct cup = new UnitProduct("1", "CUP", "Cup", "", "C", ONE, null, "S");
        state.addCategory(new Category("C", "Cups", ""));
        state.addStockItem(new StockItem("S", "Cup", MeasurementUnit.PIECE, ZERO, ONE, false));
        state.addProduct(cup);
        Order order = new Order(id, 999, "Andrew", 1, OrderType.TAKEAWAY,
                discounted ? new BigDecimal("3.34") : ZERO);
        order.setCustomerId(customer);
        order.addItem(new OrderItem(7, cup, discounted ? new BigDecimal("3") : ONE, ""));
        if (discounted) {
            BigDecimal cent = new BigDecimal("0.01");
            state.addDiscount(new DiscountPolicy(1, "Offer", DiscountType.FIXED_AMOUNT, cent, ZERO,
                    NOW.toLocalDate(), NOW.toLocalDate().plusYears(2), false, true));
            order.recordValidatedDiscount(1, 0, cent, 0);
        }
        order.changeStatus(OrderStatus.PAID);
        state.addOrder(order);
        return order;
    }

    private static void saleOrderLinks() {
        AppState state = new AppState();
        Order paid = addPaidOrder(state, 1, 0, false);
        check(!state.validateReferences(), "Paid order needs a sale");
        state.addTransaction(sale(0));
        check(state.validateReferences(), "Order ID matches without using display number");
        check(paid.getOrderId() == 1, "Stored ID is unchanged");
        paid.changeStatus(OrderStatus.COMPLETED);
        check(state.validateReferences(), "Completed order retains its sale");
        state.addTransaction(sale(20, 0));
        check(!state.validateReferences(), "Two distinct sales for one order");

        AppState unpaid = new AppState();
        unpaid.addTransaction(sale(0));
        check(!unpaid.validateReferences(), "Orphan sale");
        Order draft = order(1, 1);
        unpaid.addOrder(draft);
        check(!unpaid.validateReferences(), "Draft cannot have a sale");
        draft.cancel();
        check(!unpaid.validateReferences(), "Cancelled order cannot have a sale");

        AppState mismatchId = new AppState();
        addPaidOrder(mismatchId, 2, 0, false);
        mismatchId.addTransaction(sale(0));
        check(!mismatchId.validateReferences(), "Sale has a different order ID");

        AppState repeatedNumber = new AppState();
        addPaidOrder(repeatedNumber, 1, 0, false);
        repeatedNumber.addTransaction(sale(0));
        repeatedNumber.addOrder(order(2, 999));
        check(repeatedNumber.validateReferences(), "Daily display number may repeat across distinct IDs");
        repeatedNumber.addOrder(order(1, 2));
        check(!repeatedNumber.validateReferences(), "Duplicate numeric ID even with a draft");

        AppState registered = new AppState();
        addPaidOrder(registered, 1, 301, false);
        registered.addTransaction(sale(301));
        check(!registered.validateReferences(), "Registered order requires an existing customer");
        registered.addCustomer(new Customer(301, "Andrew", "01012345678"));
        check(registered.validateReferences(), "Order and sale share customer ID");

        AppState mismatch = new AppState();
        addPaidOrder(mismatch, 1, 301, false);
        mismatch.addCustomer(new Customer(301, "Andrew", "01012345678"));
        mismatch.addTransaction(sale(0));
        check(!mismatch.validateReferences(), "Registered order cannot match a guest sale");
        AppState wrongTotal = new AppState();
        addPaidOrder(wrongTotal, 1, 0, true);
        wrongTotal.addTransaction(sale(0));
        check(!wrongTotal.validateReferences(), "Sale amounts must match order");

        AppState wrongSplit = new AppState();
        addPaidOrder(wrongSplit, 1, 0, false);
        SaleItem split = new SaleItem(7, 1, "Cup", "", "", ONE, ONE,
                new BigDecimal("0.10"), new BigDecimal("0.10"), ZERO);
        wrongSplit.addTransaction(new Sale(10, 1, NOW, 1, 0, 1, List.of(split), new CashPayment(ONE).pay(ONE)));
        check(!wrongSplit.validateReferences(), "Equal total cannot hide incorrect tax and discount");
    }

    private static void preparationLinks() {
        AppState state = new AppState();
        state.addCategory(new Category("C", "Drinks", ""));
        state.addStockItem(new StockItem("S", "Beans", MeasurementUnit.GRAM, ZERO, ONE, false));
        Recipe recipe = new Recipe("R", "Coffee");
        recipe.addIngredient(new RecipeItem("S", ONE));
        state.addRecipe(recipe);
        MenuItem coffee = new MenuItem("1", "COFFEE", "Coffee", "", "C", ONE, null, 1);
        DrinkVariant small = new DrinkVariant("V", "Small", ONE, recipe);
        coffee.addVariant(small);
        state.addProduct(coffee);
        Order drink = order(1, 999);
        OrderItem line = new OrderItem(7, coffee, ONE, "");
        line.selectVariant(small);
        drink.addItem(line);
        state.addOrder(drink);
        drink.changeStatus(OrderStatus.PAID);
        drink.changeStatus(OrderStatus.PREPARING);
        check(!state.validateReferences(), "Preparing drink still needs a sale");
        SaleItem sold = new SaleItem(7, 1, "Coffee", "Small", "", ONE, ONE, ZERO, ZERO, ZERO);
        state.addTransaction(new Sale(10, 1, NOW, 1, 0, 1, List.of(sold), new CashPayment(ONE).pay(ONE)));
        check(state.validateReferences(), "Preparing drink retains the sale");
        drink.changeStatus(OrderStatus.READY);
        check(state.validateReferences(), "Ready drink retains the sale");
    }

    private static Return refund(int lineId) {
        ReturnItem item = new ReturnItem(lineId, ONE, ONE, ZERO, false);
        return new Return(11, 1, NOW, 10, 2, "Damaged", 1, List.of(item),
                new CashPayment(ONE).refund(ONE, "payment"));
    }

    private static void transactionLinks() {
        AppState state = new AppState();
        Sale guest = sale(0);
        state.addReceipt(new Receipt(1, guest, 1, null, "Cashier", "Shop", "", "EGP", NOW));
        check(!state.validateReferences(), "Receipt needs a sale");
        addPaidOrder(state, 1, 0, false);
        state.addTransaction(guest);
        check(state.validateReferences(), "Guest sale requires no customer record");
        state.addTransaction(refund(8));
        check(!state.validateReferences(), "Wrong original sale line");

        AppState reversed = new AppState();
        reversed.addTransaction(refund(7));
        check(!reversed.validateReferences(), "Return needs its original sale");
        addPaidOrder(reversed, 1, 0, false);
        reversed.addTransaction(guest);
        check(reversed.validateReferences(), "Return can be loaded before the sale");
    }

    private static void loyaltyLinks() {
        AppState state = new AppState();
        LoyaltyAccount account = new LoyaltyAccount(301, NOW.toLocalDate());
        state.addLoyaltyAccount(account);
        check(!state.validateReferences(), "Account needs a customer");
        state.addCustomer(new Customer(301, "Andrew", "01012345678"));
        account.addPoints(1);
        check(!state.validateReferences(), "Points require a movement");
        state.addLoyaltyMovement(new LoyaltyMovement(1, 301, 10, 1, "Earn", NOW));
        check(!state.validateReferences(), "Movement needs a transaction");
        addPaidOrder(state, 1, 301, false);
        state.addTransaction(sale(301));
        check(state.validateReferences(), "Complete loyalty chain");
        account.redeemPoints(1);
        check(!state.validateReferences(), "Balance must match movement sum");
        state.addTransaction(refund(7));
        state.addLoyaltyMovement(new LoyaltyMovement(2, 301, 11, -1, "Reversal", NOW));
        check(state.validateReferences(), "Refund reversal reconciles to zero");
        state.addCustomer(new Customer(302, "Mina", "01112345678"));
        LoyaltyAccount other = new LoyaltyAccount(302, NOW.toLocalDate());
        other.addPoints(1);
        state.addLoyaltyAccount(other);
        state.addLoyaltyMovement(new LoyaltyMovement(3, 302, 10, 1, "Earn", NOW));
        check(!state.validateReferences(), "Cannot credit another customer's sale");
        AppState orphan = new AppState();
        addPaidOrder(orphan, 1, 301, false);
        orphan.addTransaction(sale(301));
        check(!orphan.validateReferences(), "Registered sale needs a customer");
        orphan.addCustomer(new Customer(301, "Andrew", "01012345678"));
        orphan.addLoyaltyMovement(new LoyaltyMovement(1, 301, 10, 1, "Earn", NOW));
        check(!orphan.validateReferences(), "Movement needs a loyalty account");
    }

    private static StockMovement movement(String id, MovementType type, String quantity) {
        return new StockMovement(id, "B", null, null, "E", type, new BigDecimal(quantity), ONE, NOW, "");
    }

    private static AppState stock(MeasurementUnit unit, StockBatch batch) {
        AppState state = new AppState();
        state.addStockItem(new StockItem("S", "Stock", unit, ZERO, ONE, false));
        state.addBatch(batch);
        return state;
    }

    private static void stockBalances() {
        StockBatch batch = new StockBatch("B", "S", null, ONE, ONE, NOW.toLocalDate(), null);
        AppState state = stock(MeasurementUnit.PIECE, batch);
        check(state.validateReferences(), "Untouched opening stock");
        state.addStockMovement(movement("M1", MovementType.PURCHASE, "1.00"));
        check(state.validateReferences(), "Purchase counted once regardless of decimal scale");
        batch.deduct(ONE);
        check(!state.validateReferences(), "Unrecorded deduction");
        state.addStockMovement(movement("M2", MovementType.SALE, "-1"));
        check(state.validateReferences(), "Sold out");
        batch.restore(ONE);
        state.addStockMovement(movement("M3", MovementType.RETURN, "1"));
        check(state.validateReferences(), "Restored stock");
        state.addStockMovement(movement("M4", MovementType.WASTE, "1"));
        state.addStockMovement(movement("M5", MovementType.ADJUSTMENT, "-1"));
        check(!state.validateReferences(), "Positive waste invalid even if total matches");

        BigDecimal half = new BigDecimal("0.5");
        StockBatch fraction = new StockBatch("B", "S", null, half, ONE, NOW.toLocalDate(), null);
        check(!stock(MeasurementUnit.PIECE, fraction).validateReferences(), "Fractional piece");
        check(stock(MeasurementUnit.GRAM, fraction).validateReferences(), "Fractional gram");
        AppState pieces = stock(MeasurementUnit.PIECE, batch);
        pieces.addStockMovement(movement("M1", MovementType.PURCHASE, "1"));
        pieces.addStockMovement(movement("M2", MovementType.SALE, "-0.5"));
        pieces.addStockMovement(movement("M3", MovementType.RETURN, "0.5"));
        check(!pieces.validateReferences(), "Fractional piece movements cannot cancel out");
    }

    private static void inventorySaleLinks() {
        AppState state = new AppState();
        Order paid = addPaidOrder(state, 1, 0, false);
        state.addTransaction(sale(0));
        Employee manager = new Manager("1", "manager", "010", "manager@example.test", "manager",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
        InventoryManager inventory = new InventoryManager(
                Clock.fixed(NOW.toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
                new IdGenerator(state.getIdCounters()), (actor, permission) -> actor == manager);
        inventory.addStockItem(manager, state.getStockItems().get(0));
        StockBatch batch = new StockBatch("B", "S", null, ONE, ONE, NOW.toLocalDate(), null);
        inventory.addBatch(manager, batch);
        state.addBatch(batch);
        inventory.applyMovements(inventory.planConsumption(paid, 10, paid.getCashierId()));
        StockMovement movement = inventory.getSaleMovements(10).get(0);
        check("10".equals(movement.getTransactionId()) && "7".equals(movement.getSaleLineId()),
                "Inventory stores numeric sale and order line IDs as text");
        state.addStockMovement(movement);
        check(!state.validateReferences(), "Deduction must be reflected in the saved batch");
        batch.deduct(movement.getQuantityChange().negate());
        check(state.validateReferences(), "Sale-only history on an existing lot");
        check(state.createSnapshot().nextId(IdGenerator.Category.STOCK_MOVEMENT) == 2,
                "Numeric movement ID reserved in snapshot");
    }

    private static void orderQuantities() {
        WeightedProduct beans = new WeightedProduct("P", "SKU", "Beans", "", "C", ONE,
                null, null, MeasurementUnit.KILOGRAM);
        Order draft = order(1, 1);
        draft.addItem(new OrderItem(1, beans, new BigDecimal("0.25"), ""));
        AppState weighted = new AppState();
        weighted.addCategory(new Category("C", "Coffee", ""));
        weighted.addProduct(beans);
        weighted.addOrder(draft);
        check(weighted.validateReferences(), "Quarter kilogram order");

        AppState units = new AppState();
        units.addCategory(new Category("C", "Coffee", ""));
        units.addProduct(new UnitProduct("P", "SKU", "Bag", "", "C", ONE, null, null));
        units.addOrder(draft);
        check(!units.validateReferences(), "Catalog product rejects fractional unit order");
    }

    private static Return partial(int id, String net, String tax) {
        ReturnItem item = new ReturnItem(7, ONE, new BigDecimal(net), new BigDecimal(tax), false);
        return new Return(id, 1, NOW.plusMinutes(id), 10, 2, "Return", 1, List.of(item),
                new CashPayment(ONE).refund(item.getRefundAmount(), "payment"));
    }

    private static void refundBalances() {
        SaleItem line = new SaleItem(7, 1, "Cup", "", "", new BigDecimal("3"), ONE,
                new BigDecimal("0.01"), new BigDecimal("0.10"), ZERO);
        BigDecimal total = new BigDecimal("3.09");
        Sale original = new Sale(10, 1, NOW, 1, 0, 1, List.of(line), new CashPayment(total).pay(total));
        AppState state = new AppState();
        addPaidOrder(state, 1, 0, true);
        state.addTransaction(original);
        state.addTransaction(partial(12, "0.99", "0.04"));
        state.addTransaction(partial(11, "1.00", "0.03"));
        check(state.validateReferences(), "Partial refunds reconcile in timestamp order");
        state.addTransaction(partial(13, "1.00", "0.03"));
        check(state.validateReferences(), "Full refund includes rounding remainder");
        AppState snapshot = state.createSnapshot();
        check(snapshot.validateReferences(), "Refund history survives a snapshot");
        state.addTransaction(partial(14, "1.00", "0.03"));
        check(!state.validateReferences(), "Cumulative quantity exceeds sale");
        check(snapshot.validateReferences() && snapshot.getTransactions().size() == 4,
                "New refund does not change previous snapshot");
        AppState wrongTax = new AppState();
        addPaidOrder(wrongTax, 1, 0, true);
        wrongTax.addTransaction(original);
        wrongTax.addTransaction(partial(11, "0.99", "0.04"));
        check(!wrongTax.validateReferences(), "Right total but wrong net and tax split");
        AppState wrongReceipt = new AppState();
        addPaidOrder(wrongReceipt, 1, 0, true);
        wrongReceipt.addTransaction(original);
        wrongReceipt.addReceipt(new Receipt(1, sale(0), 1, null, "Cashier", "Shop", "", "EGP", NOW));
        check(!wrongReceipt.validateReferences(), "Same sale ID but different receipt amounts");
    }

    private static Order order(int id, int number) {
        return new Order(id, number, "Guest", 1, OrderType.TAKEAWAY, BigDecimal.ZERO);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
