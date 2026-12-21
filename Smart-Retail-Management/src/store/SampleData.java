package store;

import authentication_and_security.StaffAdministration.Role;
import discount.DiscountPolicy;
import discount.DiscountType;
import inventory.MeasurementUnit;
import persistence.AppState;
import persistence.DataStore;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import ui.StoreSetup;
import util.IdGenerator;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * A small, believable coffee shop for trying the app: staff for every role, stock with
 * costs, a menu, a supplier, two discounts and a loyalty customer. It is built through the
 * same LiveStore and BackOffice calls the screens use, so the sample can never hold data
 * the real app could not have created.
 */
public final class SampleData {
    /** Printed when the demo starts so testers know how to sign in. */
    public static final String SIGN_IN_HELP = """
            Sample sign-ins (password for all: demo1234):
              owner    - Owner, can do everything
              manager  - Manager, approves discounts and refunds
              cashier  - Cashier, sells and refunds with approval
              barista  - Barista, kitchen board""";

    public static final String PASSWORD = "demo1234";

    private SampleData() { }

    /** Fills a new folder with the sample shop. Returns false if a store already exists there. */
    public static boolean seedIfEmpty(Path directory) throws IOException {
        FileDataStore files = new FileDataStore(directory);
        if (files.exists()) return false;
        // Keep intermediate demo days private. Only the complete sample should survive a restart.
        StateCoordinator state = new StateCoordinator(new SampleStore());
        Clock clock = Clock.systemDefaultZone();
        seed(state, clock);
        seedHistory(state, clock);
        return files.saveIfAbsent(state.getCurrentState());
    }

    private static final class SampleStore implements DataStore {
        private AppState latest;
        public void save(AppState snapshot) { latest = snapshot; }
        public AppState load() { return latest; }
        public boolean exists() { return latest != null; }
    }

    /** Seeds an empty, unconfigured store. */
    public static void seed(StateCoordinator state, Clock clock) throws IOException {
        StoreSetup setup = new StoreSetup(state, true);
        setup.save(StoreSetup.parse("EGP", "07:00", "23:00", "14", "10", "3",
                "Thank you for visiting Smart Coffee!", true));
        LiveStore store = new LiveStore(state, clock);
        store.createOwner("Sara Owner", "01000000001", "owner@example.invalid", "owner", PASSWORD.toCharArray());
        StaffSession owner = store.login("owner", PASSWORD.toCharArray());
        BackOffice office = store.backOffice();
        office.saveShopDetails(owner, new BackOffice.ShopDetails("Smart Coffee (sample)", "12 Nile St, Cairo",
                "0225550000", "hello@example.invalid"));
        office.addStaff(owner, Role.MANAGER, "Mona Manager", "01000000002", "manager@example.invalid",
                "manager", PASSWORD.toCharArray());
        office.addStaff(owner, Role.CASHIER, "Karim Cashier", "01000000003", "cashier@example.invalid",
                "cashier", PASSWORD.toCharArray());
        office.addStaff(owner, Role.BARISTA, "Bassel Barista", "01000000004", "barista@example.invalid",
                "barista", PASSWORD.toCharArray());

        var beans = office.addStockItem(owner, "Coffee beans", MeasurementUnit.GRAM, d("500"), d("3000"), false);
        var milk = office.addStockItem(owner, "Milk", MeasurementUnit.MILLILITER, d("2000"), d("10000"), true);
        var syrup = office.addStockItem(owner, "Vanilla syrup", MeasurementUnit.MILLILITER, d("200"), d("1000"), false);
        var croissants = office.addStockItem(owner, "Croissants", MeasurementUnit.PIECE, d("5"), d("30"), true);
        var water = office.addStockItem(owner, "Water bottles", MeasurementUnit.PIECE, d("10"), d("48"), false);

        var supplier = office.addSupplier(owner, "Delta Coffee Supplies", "Hany Adel", "0223334444",
                "orders@example.invalid", "Industrial Zone, Giza");
        LocalDate today = LocalDate.now(clock);
        office.receiveDelivery(owner, supplier.id(), "INV-1001", List.of(
                new BackOffice.DeliveryLine(beans.id(), d("3000"), d("0.60"), null),
                new BackOffice.DeliveryLine(milk.id(), d("10000"), d("0.04"), today.plusDays(7)),
                new BackOffice.DeliveryLine(syrup.id(), d("1000"), d("0.25"), null),
                new BackOffice.DeliveryLine(croissants.id(), d("30"), d("12"), today.plusDays(2)),
                new BackOffice.DeliveryLine(water.id(), d("48"), d("4"), null)), null, "Bank transfer");

        office.addStarterCategories(owner);
        String drinks = office.categories(owner).stream().filter(c -> c.name().equalsIgnoreCase("Hot drinks"))
                .findFirst().orElse(office.categories(owner).getFirst()).id();
        String food = office.categories(owner).stream().filter(c -> c.name().equalsIgnoreCase("Pastries"))
                .findFirst().orElse(office.categories(owner).getLast()).id();

        office.addDrink(owner, "Espresso", drinks, 2, List.of(
                size("Single", "35", beans.id(), "9"),
                size("Double", "50", beans.id(), "18")));
        office.addDrink(owner, "Latte", drinks, 4, List.of(
                new BackOffice.Size("Regular", d("60"), List.of(
                        new BackOffice.Ingredient(beans.id(), d("18")), new BackOffice.Ingredient(milk.id(), d("200")))),
                new BackOffice.Size("Large", d("75"), List.of(
                        new BackOffice.Ingredient(beans.id(), d("18")), new BackOffice.Ingredient(milk.id(), d("300"))))));
        office.addDrink(owner, "Vanilla latte", drinks, 5, List.of(
                new BackOffice.Size("Regular", d("70"), List.of(
                        new BackOffice.Ingredient(beans.id(), d("18")), new BackOffice.Ingredient(milk.id(), d("200")),
                        new BackOffice.Ingredient(syrup.id(), d("20"))))));
        office.addItem(owner, "Butter croissant", food, d("45"), croissants.id());
        office.addItem(owner, "Water", food, d("15"), water.id());

        state.update(data -> {
            data.addDiscount(new DiscountPolicy(data.nextId(IdGenerator.Category.DISCOUNT_POLICY), "Student 10%",
                    DiscountType.PERCENTAGE, d("10"), BigDecimal.ZERO, today.minusDays(1), today.plusYears(1), false, true));
            data.addDiscount(new DiscountPolicy(data.nextId(IdGenerator.Category.DISCOUNT_POLICY), "Manager 20 off",
                    DiscountType.FIXED_AMOUNT, d("20"), d("100"), today.minusDays(1), today.plusYears(1), true, true));
            return null;
        });
        store.registerCustomer(owner, "Laila Regular", "01011112222", "laila@example.invalid", true);
    }

    /**
     * Two weeks of paid, handed-over sales before today and this month's running costs, so
     * the reports, the chart and Laila's points have something to show. Each sale goes
     * through the till with the clock set to that day.
     */
    public static void seedHistory(StateCoordinator state, Clock clock) throws IOException {
        java.time.ZoneId zone = clock.getZone();
        LocalDate today = LocalDate.now(clock);
        LiveStore now = new LiveStore(state, clock);
        StaffSession cashier = now.login("cashier", PASSWORD.toCharArray());
        StaffSession barista = now.login("barista", PASSWORD.toCharArray());
        StaffSession manager = now.login("manager", PASSWORD.toCharArray());
        java.util.Map<String, String> ids = new java.util.HashMap<>();
        for (var product : state.getCurrentState().getProducts()) ids.put(product.getName(), product.getProductId());
        int laila = now.findCustomers(cashier, "Laila").getFirst().id();
        // Opening stock two weeks ago. Stock cannot be sold before it arrives, so the past
        // sales draw on this delivery; today's delivery from seed() stays for the demo.
        StaffSession owner = now.login("owner", PASSWORD.toCharArray());
        LocalDate opening = today.minusDays(14);
        BackOffice past = new LiveStore(state, Clock.fixed(opening.atTime(7, 30).atZone(zone).toInstant(), zone))
                .backOffice();
        java.util.Map<String, String> stock = new java.util.HashMap<>();
        for (var item : past.stock(owner)) stock.put(item.name(), item.id());
        past.receiveDelivery(owner, past.suppliers(owner).getFirst().id(), "INV-0990", List.of(
                new BackOffice.DeliveryLine(stock.get("Coffee beans"), d("1500"), d("0.58"), null),
                new BackOffice.DeliveryLine(stock.get("Milk"), d("15000"), d("0.04"), today.plusDays(3)),
                new BackOffice.DeliveryLine(stock.get("Vanilla syrup"), d("500"), d("0.25"), null),
                new BackOffice.DeliveryLine(stock.get("Water bottles"), d("24"), d("4"), null)), null, "Bank transfer");
        String[][] baskets = {
                {"Latte", "V1"}, {"Espresso", "V2"}, {"Water", null}, {"Vanilla latte", "V1"},
                {"Espresso", "V1"}, {"Latte", "V2"}, {"Latte", "V1"}};
        int pick = 0;
        for (int back = 13; back >= 1; back--) {
            LocalDate day = today.minusDays(back);
            int orders = 2 + (back * 7) % 4;
            for (int n = 0; n < orders; n++) {
                Clock at = Clock.fixed(day.atTime(8 + n * 2, 10 + n * 7).atZone(zone).toInstant(), zone);
                LiveStore till = new LiveStore(state, at);
                Cart cart = new Cart();
                for (int line = 0; line <= (back + n) % 2; line++) {
                    String[] item = baskets[pick++ % baskets.length];
                    String variant = item[1] == null ? null : variantId(state, ids.get(item[0]), item[1]);
                    cart.add(new Cart.Line(ids.get(item[0]), variant, java.util.Map.of(), 1, ""));
                }
                if ((back + n) % 3 == 0) cart.setCustomerId(laila);
                till.checkout(cashier, cart, new payment.CashPayment(new BigDecimal("500")));
                for (var ticket : till.kitchenBoard(barista)) {
                    till.advanceTicket(barista, ticket.ticketId(), null);
                    till.advanceTicket(barista, ticket.ticketId(), null);
                    till.advanceTicket(cashier, ticket.ticketId(), null);
                }
            }
        }
        Accounts accounts = now.accounts();
        LocalDate first = today.withDayOfMonth(1);
        accounts.recordExpense(manager, expense_transaction_queries.Expense.Category.RENT, "Shop rent",
                new BigDecimal("2000"), first, "Bank transfer");
        accounts.recordExpense(manager, expense_transaction_queries.Expense.Category.UTILITIES, "Electricity and water",
                new BigDecimal("400"), today.minusDays(Math.min(5, today.getDayOfMonth() - 1)), "Bill 2291");
    }

    /** "V1" is a drink's first size and "V2" its second, whatever IDs the menu gave them. */
    private static String variantId(StateCoordinator state, String productId, String which) {
        var product = state.getCurrentState().getProducts().stream()
                .filter(p -> p.getProductId().equals(productId)).findFirst().orElseThrow();
        var sizes = ((product.MenuItem) product).getAvailableVariants();
        return sizes.get(Math.min(sizes.size() - 1, which.equals("V1") ? 0 : 1)).getVariantId();
    }

    private static BackOffice.Size size(String name, String price, String stockId, String grams) {
        return new BackOffice.Size(name, d(price), List.of(new BackOffice.Ingredient(stockId, d(grams))));
    }

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }
}
