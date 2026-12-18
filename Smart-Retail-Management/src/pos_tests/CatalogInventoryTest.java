package pos_tests;

import authentication_and_security.Barista;
import authentication_and_security.Employee;
import authentication_and_security.Manager;
import inventory.*;
import order.*;
import product.*;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

public class CatalogInventoryTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    private static final Clock CLOCK = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    // Test identities only. Production must resolve permissions from the current state.
    private static final Employee manager = new Manager("1", "manager", "010", "manager@example.test", "manager",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee guest = new Barista("5", "guest", "010", "guest@example.test", "guest",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static int passed;

    private static BigDecimal n(int value) {
        return BigDecimal.valueOf(value);
    }

    private static StockBatch lot(String id, String stock, int qty, int price, LocalDate expiry) {
        return new StockBatch(id, stock, "P", n(qty), n(price), TODAY.minusDays(10), expiry);
    }

    private static Order order(int id) {
        return new Order(id, id, "Ahmed", 1, OrderType.TAKEAWAY, n(0));
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        passed++;
        System.out.println("PASS: " + label);
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable action, String label) {
        try {
            action.run();
        } catch (RuntimeException error) {
            if (!type.isInstance(error)) throw error;
            check(true, label);
            return;
        }
        throw new AssertionError(label);
    }

    public static void main(String[] args) {
        ProductManager products = new ProductManager((actor, permission) -> actor == manager);
        InventoryManager stock = new InventoryManager(CLOCK, new IdGenerator(), (actor, permission) -> actor == manager);
        MenuService menu = new MenuService(products, stock);
        Category category = new Category("C", "Coffee", "");
        reject(SecurityException.class, () -> products.addCategory(guest, category), "Deny catalog edit");
        products.addCategory(manager, category);
        reject(IllegalArgumentException.class, () -> products.addCategory(manager,
                new Category("D", "coffee", "")), "Reject duplicate category name");
        UnitProduct mug = new UnitProduct("M", "MUG", "Cup", "", "C", n(20), null, "cups");
        products.addProduct(manager, mug);
        check(menu.getAvailableProducts().equals(List.of(mug)), "Live product registration");
        check(!menu.isProductAvailable("M"), "Missing stock");
        reject(IllegalArgumentException.class, () -> products.addProduct(manager,
                new UnitProduct("N", "mug", "Other", "", "C", n(10), null, "cups")), "Duplicate SKU");
        check(products.searchProducts("mUg").equals(List.of(mug)), "SKU search");
        products.changePrice(manager, "M", n(25));
        check(products.findProduct("M").getBasePrice().equals(n(25)), "Change price");
        StockItem cups = new StockItem("cups", "Cups", MeasurementUnit.PIECE, n(2), n(10), false);
        reject(SecurityException.class, () -> stock.addStockItem(guest, cups), "Deny inventory edit");
        stock.addStockItem(manager, cups);
        stock.addBatch(manager, lot("late", "cups", 3, 4, null));
        stock.addBatch(manager, lot("early", "cups", 2, 2, TODAY));
        stock.addBatch(manager, lot("old", "cups", 90, 1, TODAY.minusDays(1)));
        check(stock.getAvailableQuantity("cups").equals(n(5)), "Include today and exclude expired lots");
        check(stock.getExpiryAlerts().size() == 2, "Expired and expiring alerts");
        check(menu.isProductAvailable("M"), "Direct retail stock");
        products.setAvailability(manager, "M", false);
        check(!menu.isProductAvailable("M"), "Live availability change");
        products.setAvailability(manager, "M", true);
        Order sale = order(1);
        sale.addItem(new OrderItem(1, mug, n(3), ""));
        sale.addItem(new OrderItem(2, mug, n(3), ""));
        check(!stock.canFulfill(sale), "Aggregate repeated lines");
        reject(IllegalStateException.class, () -> stock.planConsumption(sale, 10, 1), "No double allocation");
        check(stock.getAvailableQuantity("cups").equals(n(5)), "Shortage preserves lots");
        sale.updateQuantity(2, n(1));
        check(stock.canFulfill(sale), "Sufficient combined stock");
        var plan = stock.planConsumption(sale, 10, 1);
        var moves = plan.getMovements();
        check(moves.size() == 3 && moves.get(0).getBatchId().equals("early"), "FEFO split");
        check(moves.get(2).getSaleLineId().equals("2"), "Line reference");
        check(moves.stream().map(StockMovement::getTotalCost).reduce(n(0), BigDecimal::add)
                .compareTo(n(12)) == 0, "Historical cost");
        check(stock.getAvailableQuantity("cups").equals(n(5)), "Planning preserves quantities");
        reject(IllegalStateException.class, () -> stock.applyMovements(plan), "Reject unpaid order");
        var other = stock.planConsumption(sale, 11, 1);
        sale.changeStatus(OrderStatus.PAID);
        stock.applyMovements(plan);
        check(stock.getAvailableQuantity("cups").equals(n(1)), "Apply once");
        check(stock.getSaleMovements(10).equals(moves), "Keep movement history");
        reject(IllegalStateException.class, () -> stock.applyMovements(plan), "Reject replay");
        reject(IllegalStateException.class, () -> stock.applyMovements(other), "Reject stale plan");
        reject(IllegalStateException.class, () -> stock.planConsumption(sale, 12, 1), "Reject duplicate order");
        check(stock.getLowStockAlerts().size() == 1, "Low stock alert");
        check(stock.suggestReorderQuantity("cups").equals(n(9)), "Reorder to target");
        stock.addStockItem(manager, new StockItem("beans", "Beans", MeasurementUnit.GRAM, n(1), n(100), true));
        stock.addBatch(manager, lot("beans1", "beans", 20, 1, TODAY.plusDays(9)));
        Recipe recipe = new Recipe("R", "Coffee");
        recipe.addIngredient(new RecipeItem("beans", n(20)));
        MenuItem drink = new MenuItem("D", "LAT", "Latte", "", "C", n(20), null, 2);
        DrinkVariant variant = new DrinkVariant("V", "Small", n(25), recipe);
        drink.addVariant(variant);
        DrinkOption milk = new DrinkOption("milk", "Milk", n(0), 1, List.of(new RecipeAdjustment("milk", n(1))));
        DrinkOption black = new DrinkOption("black", "Black", n(0), 1, List.of());
        drink.addOptionGroup(new OptionGroup("G", "Style", 1, 1, true, List.of(milk, black)));
        products.addProduct(manager, drink);
        check(menu.isProductAvailable("D"), "Find feasible required option");
        black.setAvailable(false);
        check(!menu.isProductAvailable("D"), "All required options unavailable or short");
        black.setAvailable(true);
        Order coffee = order(2);
        OrderItem line = new OrderItem(3, drink, n(1), "");
        line.selectVariant(variant);
        line.addOption(new SelectedOption(black, 1));
        coffee.addItem(line);
        check(stock.canFulfill(coffee), "Configured drink demand");
        check(stock.getAvailableQuantity("beans").equals(n(20)), "Availability never deducts");
        WeightedProduct bag = new WeightedProduct("W", "KG", "Beans", "", "C", n(500), null,
                "beans", MeasurementUnit.KILOGRAM);
        products.addProduct(manager, bag);
        check(menu.isProductAvailable("W"), "Fractional weight available");
        coffee.addItem(new OrderItem(4, bag, new BigDecimal("0.010"), ""));
        check(!stock.canFulfill(coffee), "Combine recipe and retail grams");
        products.removeProduct(manager, "M");
        check(!menu.isProductAvailable("M") && !products.findProduct("M").isActive(), "Soft delete");
        System.out.println("ALL " + passed + " CATALOG AND INVENTORY TESTS PASSED");
    }
}
