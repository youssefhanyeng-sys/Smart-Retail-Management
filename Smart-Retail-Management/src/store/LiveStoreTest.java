package store;

import persistence.TestUpdates;
import Setup.StoreSettings;
import authentication_and_security.*;
import business_errors.BusinessException;
import inventory.MeasurementUnit;
import inventory.StockBatch;
import inventory.StockItem;
import kitchen.KitchenTicket;
import order.Order;
import order.OrderStatus;
import payment.CardPayment;
import payment.CashPayment;
import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import product.*;
import receipt.Receipt;
import transaction.returns.Return;
import transaction.sale.SaleItem;
import ui.StoreSetup;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.math.BigDecimal.*;

/** Staff sign-in, a real sale, the kitchen queue and an approved refund on a saved store. */
public final class LiveStoreTest {
    private static final String SECRET = UUID.randomUUID().toString();
    private static final LocalDate HIRED = LocalDate.of(2026, 1, 1);
    private static int passed;

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("coffee-live-");
        try {
            Path folder = root.resolve("shop");
            StateCoordinator state = new StateCoordinator(new FileDataStore(folder));
            StoreSetup setup = new StoreSetup(state, true);
            LiveStore store = setup.liveStore();
            check(!store.isConfigured() && !store.hasStaff(), "Empty store");
            rejects(() -> store.createOwner("Owner", "010", "owner@example.test", "owner", SECRET.toCharArray()),
                    "Owner before setup");
            setup.save(new StoreSettings("EGP", LocalTime.of(8, 0), LocalTime.MIDNIGHT, new BigDecimal("0.14"),
                    new BigDecimal("0.10"), 2, "", false));

            store.createOwner("Store Owner", "010", "owner@example.test", "Owner", SECRET.toCharArray());
            check(store.hasStaff(), "Owner created");
            rejects(() -> store.createOwner("Second", "011", "two@example.test", "two", SECRET.toCharArray()),
                    "Second owner through setup");
            check(store.login("OWNER", SECRET.toCharArray()).getRole().equals("OWNER"), "Owner signs in");
            rejects(() -> store.login("owner", "wrong".toCharArray()), "Wrong password");
            rejects(() -> store.login("nobody", SECRET.toCharArray()), "Unknown user");

            seed(state, SECRET);
            StaffSession cashier = store.login("cashier", SECRET.toCharArray());
            StaffSession barista = store.login("barista", SECRET.toCharArray());
            StaffSession manager = store.login("manager", SECRET.toCharArray());
            check(cashier.allows(Permission.PROCESS_SALE) && !cashier.allows(Permission.APPROVE_REFUND),
                    "Cashier role");

            var catalog = store.catalog(cashier);
            check(catalog.getMenu().getAvailableProducts().size() == 2
                    && catalog.getMenu().isProductAvailable("10") && catalog.getMenu().isProductAvailable("11"), "Menu");
            rejects(() -> store.catalog(barista), "Barista opens the till");

            Cart cart = new Cart();
            cart.add(new Cart.Line("10", "L", Map.of("shot", 1), 2, "Oat milk"));
            cart.add(new Cart.Line("11", null, Map.of(), 1, ""));
            cart.setPickupName("Mona");
            Order preview = store.preview(cashier, cart);
            check(money(preview.calculateSubtotal(), "175.00") && money(preview.calculateTax(), "24.50")
                    && money(preview.calculateTotal(), "199.50"), "Basket priced from saved menu");
            long before = state.getCurrentState().getVersion();
            check(state.getCurrentState().getOrders().isEmpty(), "Preview saved nothing");

            rejects(() -> store.checkout(barista, cart, new CashPayment(new BigDecimal("200"))), "Barista sells");
            rejects(() -> store.checkout(cashier, cart, new CardPayment("T-1", false)), "Declined card");
            rejects(() -> store.checkout(cashier, cart, new CashPayment(TEN)), "Too little cash");
            check(state.getCurrentState().getVersion() == before, "Failed payments saved nothing");

            Receipt receipt = store.checkout(cashier, cart, new CashPayment(new BigDecimal("200")));
            check(money(receipt.getTotal(), "199.50") && money(receipt.getPayment().getChange(), "0.50")
                    && receipt.getCustomerName().equals("Mona") && receipt.getCashierName().equals("Till Cashier"),
                    "Receipt");

            AppState saved = new FileDataStore(folder).load();
            check(saved.getReceipts().size() == 1 && saved.getOrders().getFirst().getStatus() == OrderStatus.PAID,
                    "Sale saved to disk");
            check(remaining(saved, "B1", "960") && remaining(saved, "K1", "19"), "Stock deducted on disk");
            check(saved.getStockMovements().size() == 2, "Stock movements saved");
            check(saved.getKitchenTickets().size() == 1, "Drink queued for the kitchen");

            Cart many = new Cart();
            many.add(new Cart.Line("11", null, Map.of(), 50, ""));
            rejects(() -> store.preview(cashier, many), "More cookies than in stock");

            var board = store.kitchenBoard(barista);
            check(board.size() == 1 && board.getFirst().getLines().size() == 2
                    && board.getFirst().getLines().getFirst().getInstructions().equals("Oat milk"), "Kitchen board");
            int ticket = board.getFirst().getTicketId();
            rejects(() -> store.advanceTicket(cashier, ticket, OrderStatus.PAID), "Cashier starts a drink");
            check(store.advanceTicket(barista, ticket, OrderStatus.PAID) == OrderStatus.PREPARING, "Start");
            rejects(() -> store.advanceTicket(barista, ticket, OrderStatus.PAID), "Stale kitchen screen");
            rejects(() -> store.advanceTicket(manager, ticket, OrderStatus.PREPARING), "Other barista finishes");

            int coffeeLine = line(receipt, "Coffee");
            int cookieLine = line(receipt, "Cookie");
            rejects(() -> store.quoteRefund(cashier, receipt.getReceiptNumber(), Map.of(cookieLine, ONE), "Stale"),
                    "Refund before hand-over");

            check(store.advanceTicket(barista, ticket, OrderStatus.PREPARING) == OrderStatus.READY, "Ready");
            check(store.advanceTicket(cashier, ticket, OrderStatus.READY) == OrderStatus.COMPLETED, "Handed over");
            check(store.kitchenBoard(cashier).isEmpty(), "Queue cleared");

            var quote = store.quoteRefund(cashier, receipt.getReceiptNumber(), Map.of(cookieLine, ONE), "Stale");
            check(money(quote.getAmount(), "28.50") && quote.getPaymentMethod().equals("CASH"), "Refund quote with tax");
            rejects(() -> store.quoteRefund(barista, receipt.getReceiptNumber(), Map.of(cookieLine, ONE), "x"),
                    "Barista refunds");
            rejects(() -> store.refund(cashier, quote, "cashier", SECRET.toCharArray(), true), "Self approval");
            rejects(() -> store.refund(cashier, quote, "manager", "wrong".toCharArray(), true), "Bad approver password");
            rejects(() -> store.refund(manager, quote, "manager", SECRET.toCharArray(), true),
                    "Manager approves own refund");
            Return refund = store.refund(cashier, quote, "manager", SECRET.toCharArray(), true);
            check(money(refund.getTotal(), "28.50") && refund.getApproverId() == 3, "Refund recorded");
            rejects(() -> store.refund(cashier, quote, "manager", SECRET.toCharArray(), true), "Same refund twice");
            rejects(() -> store.quoteRefund(cashier, receipt.getReceiptNumber(), Map.of(cookieLine, ONE), "Again"),
                    "Refund more than sold");
            var sale = store.findSale(cashier, receipt.getReceiptNumber());
            check(sale.getLines().stream().anyMatch(l -> l.getSaleLineId() == cookieLine && l.remaining().signum() == 0)
                    && money(sale.getRefunded(), "28.50"), "Refund history");
            var partial = store.quoteRefund(cashier, receipt.getReceiptNumber(), Map.of(coffeeLine, ONE), "Spilled");
            check(money(partial.getAmount(), "85.50"), "Partial drink refund");

            Cart cookies = new Cart();
            cookies.add(new Cart.Line("11", null, Map.of(), 2, ""));
            Receipt card = store.checkout(cashier, cookies, new CardPayment("T-2", true));
            check(state.getCurrentState().getKitchenTickets().size() == 1, "Cookies skip the kitchen");
            var cardQuote = store.quoteRefund(manager, card.getReceiptNumber(), Map.of(line(card, "Cookie"), ONE), "Broken");
            rejects(() -> store.refund(manager, cardQuote, "owner", SECRET.toCharArray(), false), "Terminal declined");
            check(store.refund(manager, cardQuote, "owner", SECRET.toCharArray(), true).getRefundResult()
                    .getExternalReference().equals("T-2"), "Card refund to the original reference");
            check(store.receipts(cashier).getFirst().getReceiptNumber() == card.getReceiptNumber(), "Newest first");

            StateCoordinator reopened = new StateCoordinator(new FileDataStore(folder));
            LiveStore again = new LiveStore(reopened);
            StaffSession next = again.login("cashier", SECRET.toCharArray());
            check(again.receipts(next).size() == 2
                    && again.findSale(next, receipt.getReceiptNumber()).getRefunded().compareTo(new BigDecimal("28.50")) == 0
                    && reopened.getCurrentState().getOrders().stream().allMatch(o -> o.getStatus() == OrderStatus.COMPLETED),
                    "Everything reloads after a restart");

            deactivate(reopened, "2");
            rejects(() -> again.checkout(next, cookies, new CashPayment(new BigDecimal("100"))),
                    "Deactivated cashier keeps selling");
            rejects(() -> again.login("cashier", SECRET.toCharArray()), "Deactivated cashier signs in");
            System.out.println("Live store checks passed (" + passed + ")");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    /** Three staff (cashier, manager, barista) sharing {@code secret}, plus coffee and cookies in stock. */
    public static void seed(StateCoordinator state, String secret) throws Exception {
        TestUpdates.update(state, data -> {
            data.addEmployee(new Cashier("2", "Till Cashier", "020", "c@example.test", "cashier", ZERO, HIRED,
                    secret.toCharArray()));
            data.addEmployee(new Manager("3", "Shift Manager", "030", "m@example.test", "manager", ZERO, HIRED,
                    secret.toCharArray()));
            data.addEmployee(new Barista("4", "Bar Barista", "040", "b@example.test", "barista", ZERO, HIRED,
                    secret.toCharArray()));
            data.addCategory(new Category("C", "Cafe", ""));
            data.addStockItem(new StockItem("beans", "Beans", MeasurementUnit.GRAM, valueOf(100), valueOf(2000), false));
            data.addStockItem(new StockItem("cookies", "Cookies", MeasurementUnit.PIECE, valueOf(5), valueOf(40), false));
            data.addBatch(new StockBatch("B1", "beans", null, valueOf(1000), new BigDecimal("0.50"),
                    LocalDate.now().minusDays(1), null));
            data.addBatch(new StockBatch("K1", "cookies", null, valueOf(20), TEN, LocalDate.now().minusDays(1), null));
            MenuItem coffee = new MenuItem("10", "COF", "Coffee", "", "C", valueOf(50), null, 3);
            for (String[] size : new String[][]{{"R", "Regular", "50", "10"}, {"L", "Large", "65", "15"}}) {
                Recipe recipe = new Recipe("coffee-" + size[0], size[1] + " coffee");
                recipe.addIngredient(new RecipeItem("beans", new BigDecimal(size[3])));
                data.addRecipe(recipe);
                coffee.addVariant(new DrinkVariant(size[0], size[1], new BigDecimal(size[2]), recipe));
            }
            coffee.addOptionGroup(new OptionGroup("extras", "Extras", 0, 1, false, List.of(new DrinkOption("shot",
                    "Extra shot", TEN, 1, List.of(new RecipeAdjustment("beans", valueOf(5)))))));
            data.addProduct(coffee);
            data.addProduct(new UnitProduct("11", "CK", "Cookie", "", "C", valueOf(25), null, "cookies"));
            return null;
        });
    }

    private static void deactivate(StateCoordinator state, String id) throws Exception {
        TestUpdates.update(state, data -> {
            var employees = new EmployeeManager(data);
            var auth = new AuthenticationService(employees);
            Employee owner = auth.login("owner", SECRET.toCharArray());
            employees.deactivateEmployee(owner, id);
            return null;
        });
    }

    private static int line(Receipt receipt, String product) {
        return receipt.getItems().stream().filter(i -> i.getProductName().equals(product))
                .mapToInt(SaleItem::getSaleLineId).findFirst().orElseThrow();
    }

    private static boolean remaining(AppState state, String batch, String expected) {
        return state.getBatches().stream().anyMatch(b -> b.getBatchId().equals(batch)
                && b.getRemainingQuantity().compareTo(new BigDecimal(expected)) == 0);
    }

    private static boolean money(BigDecimal actual, String expected) {
        return actual.compareTo(new BigDecimal(expected)) == 0;
    }

    @FunctionalInterface
    private interface Action { void run() throws Exception; }

    private static void rejects(Action action, String name) {
        try {
            action.run();
        } catch (BusinessException | IllegalArgumentException | IllegalStateException | SecurityException expected) {
            passed++;
            return;
        } catch (Exception unexpected) {
            throw new AssertionError(name + ": unexpected " + unexpected, unexpected);
        }
        throw new AssertionError("Not rejected: " + name);
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError("FAIL: " + name);
        passed++;
    }
}
