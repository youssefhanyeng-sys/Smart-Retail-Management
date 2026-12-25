package store;

import Setup.StoreSettings;
import authentication_and_security.StaffAdministration.Role;
import business_errors.BusinessException;
import inventory.MeasurementUnit;
import inventory.MovementType;
import order.OrderStatus;
import payment.CashPayment;
import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import receipt.Receipt;
import store.BackOffice.Ingredient;
import store.BackOffice.ShopDetails;
import store.BackOffice.Size;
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

import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;

/** A new store set up only through the back office: staff, shop details, stock, menu, a sale and a refund. */
public final class BackOfficeTest {
    private static final String SECRET = "pw-" + UUID.randomUUID();
    private static int passed;

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("coffee-office-");
        try {
            Path folder = root.resolve("shop");
            StateCoordinator state = new StateCoordinator(new FileDataStore(folder));
            StoreSetup setup = new StoreSetup(state, true);
            setup.save(new StoreSettings("EGP", LocalTime.of(7, 0), LocalTime.MIDNIGHT, ZERO, ZERO, 2, "", false));
            LiveStore store = setup.liveStore();
            BackOffice office = store.backOffice();
            store.createOwner("Nour Owner", "010", "nour@example.test", "nour", SECRET.toCharArray());
            StaffSession owner = store.login("nour", SECRET.toCharArray());

            // Staff
            office.addStaff(owner, Role.MANAGER, "Sami Manager", "011", "sami@example.test", "sami",
                    SECRET.toCharArray());
            StaffSession manager = store.login("sami", SECRET.toCharArray());
            rejects(() -> office.addStaff(manager, Role.MANAGER, "Other", "012", "o@example.test", "other",
                    SECRET.toCharArray()), "Manager adds a manager");
            var cashierView = office.addStaff(manager, Role.CASHIER, "Lina Cashier", "013", "lina@example.test",
                    "lina", SECRET.toCharArray());
            office.addStaff(manager, Role.BARISTA, "Omar Barista", "014", "omar@example.test", "omar",
                    SECRET.toCharArray());
            rejects(() -> office.addStaff(owner, Role.CASHIER, "Dup", "015", "d@example.test", "LINA",
                    SECRET.toCharArray()), "Duplicate username");
            rejects(() -> office.addStaff(owner, Role.CASHIER, "Short", "015", "s@example.test", "short",
                    "abc".toCharArray()), "Short password");
            rejects(() -> office.addStaff(owner, Role.CASHIER, "Bad", "015", "bad-email", "bad",
                    SECRET.toCharArray()), "Bad email");
            StaffSession cashier = store.login("lina", SECRET.toCharArray());
            StaffSession barista = store.login("omar", SECRET.toCharArray());
            rejects(() -> office.staff(cashier), "Cashier lists staff");
            check(office.staff(owner).size() == 4 && office.staff(owner).getFirst().getRole() == Role.OWNER, "Staff list");
            String samiId = office.staff(owner).stream().filter(s -> s.getUsername().equals("sami")).findFirst()
                    .orElseThrow().getId();
            rejects(() -> office.deactivate(manager, samiId), "Manager deactivates self");
            rejects(() -> office.resetPassword(manager, office.staff(owner).getFirst().getId(), "newpassword".toCharArray()),
                    "Manager resets the owner's password");
            office.resetPassword(manager, cashierView.getId(), "lina-new-pass".toCharArray());
            rejects(() -> store.login("lina", SECRET.toCharArray()), "Old password after reset");
            StaffSession lina = store.login("lina", "lina-new-pass".toCharArray());
            rejects(() -> office.deactivate(owner, office.staff(owner).getFirst().getId()), "Last owner");

            // Shop details
            rejects(() -> office.saveShopDetails(manager, new ShopDetails("Bean There", "1 Nile St", "0100", "a@b.co")),
                    "Manager edits shop details");
            rejects(() -> office.saveShopDetails(owner, new ShopDetails("Bean There", "1 Nile St", "phone!", "a@b.co")),
                    "Bad shop phone");
            office.saveShopDetails(owner, new ShopDetails("Bean There", "1 Nile St, Cairo", "+20 100 000 0000",
                    "hello@beanthere.test"));
            check(office.shopDetails(cashier).getName().equals("Bean There"), "Shop details saved");

            // Categories and stock
            check(office.addStarterCategories(manager).size() == 4, "Starter categories");
            check(office.addStarterCategories(manager).isEmpty(), "Starter categories only once");
            rejects(() -> office.addCategory(manager, "hot DRINKS"), "Duplicate category");
            var hot = office.categories(manager).getFirst();
            var pastries = office.categories(manager).stream().filter(c -> c.getName().equals("Pastries"))
                    .findFirst().orElseThrow();
            rejects(() -> office.addStockItem(cashier, "Beans", MeasurementUnit.GRAM, ZERO, ZERO, false),
                    "Cashier adds stock items");
            var beans = office.addStockItem(manager, "Coffee beans", MeasurementUnit.GRAM, new BigDecimal("200"),
                    new BigDecimal("2000"), false);
            var milk = office.addStockItem(manager, "Milk", MeasurementUnit.MILLILITER, new BigDecimal("1000"),
                    new BigDecimal("5000"), true);
            var croissants = office.addStockItem(manager, "Croissants", MeasurementUnit.PIECE, new BigDecimal("3"),
                    new BigDecimal("20"), true);
            rejects(() -> office.addStockItem(manager, "Bad", MeasurementUnit.PIECE, new BigDecimal("1.5"),
                    new BigDecimal("3"), false), "Half a piece");
            rejects(() -> office.addSupplier(cashier, "Bean Co", "", "0100", "", ""), "Cashier adds suppliers");
            var beanCo = office.addSupplier(manager, "Bean Co", "Hany", "0100", "", "");
            rejects(() -> office.receiveStock(manager, beanCo.getId(), "INV-1", milk.getId(), new BigDecimal("4000"),
                    new BigDecimal("0.03"), null), "Perishable without expiry");
            rejects(() -> office.receiveStock(cashier, beanCo.getId(), "INV-1", beans.getId(), new BigDecimal("1"),
                    new BigDecimal("1"), null), "Cashier receives deliveries");
            LocalDate expiry = LocalDate.now().plusDays(5);
            office.receiveStock(manager, beanCo.getId(), "INV-7", beans.getId(), new BigDecimal("1000"),
                    new BigDecimal("0.80"), null);
            rejects(() -> office.receiveStock(manager, beanCo.getId(), "INV-7", beans.getId(), new BigDecimal("1"),
                    new BigDecimal("1"), null), "Same invoice twice");
            office.receiveDelivery(owner, beanCo.getId(), "INV-8", List.of(
                    new BackOffice.DeliveryLine(milk.getId(), new BigDecimal("4000"), new BigDecimal("0.03"), expiry),
                    new BackOffice.DeliveryLine(croissants.getId(), new BigDecimal("10"), new BigDecimal("12"), expiry)),
                    new BigDecimal("100"), "Cash");
            var afterDelivery = state.getCurrentState();
            check(afterDelivery.getTransactions().stream().filter(t -> t instanceof transaction.purchase.Purchase).count() == 2,
                    "Deliveries saved as purchases");
            check(afterDelivery.getSuppliers().size() == 1, "Supplier saved");
            office.recordWaste(manager, croissants.getId(), new BigDecimal("1"), "Dropped");
            rejects(() -> office.recordWaste(manager, croissants.getId(), new BigDecimal("100"), "Too much"),
                    "Waste beyond stock");
            check(state.getCurrentState().getTransactions().stream()
                    .anyMatch(t -> t instanceof inventory.StockAdjustment), "Waste saved");
            office.receiveStock(manager, beanCo.getId(), "INV-9", croissants.getId(), BigDecimal.ONE,
                    new BigDecimal("12"), expiry);
            var stock = office.stock(manager);
            check(stock.stream().anyMatch(s -> s.getId().equals(beans.getId()) && s.getOnHand().compareTo(new BigDecimal("1000")) == 0)
                    && stock.stream().noneMatch(BackOffice.StockView::low), "Stock on hand");

            // Menu
            rejects(() -> office.addItem(manager, "Croissant", pastries.getId(), new BigDecimal("40"), beans.getId()),
                    "Item sold by the piece from grams");
            var croissant = office.addItem(manager, "Croissant", pastries.getId(), new BigDecimal("40"), croissants.getId());
            rejects(() -> office.addDrink(manager, "Latte", hot.getId(), 4, List.of(
                    new Size("Small", new BigDecimal("55"), List.of()))), "Size without recipe");
            var latte = office.addDrink(manager, "Latte", hot.getId(), 4, List.of(
                    new Size("Small", new BigDecimal("55"), List.of(new Ingredient(beans.getId(), new BigDecimal("18")),
                            new Ingredient(milk.getId(), new BigDecimal("150")))),
                    new Size("Large", new BigDecimal("70"), List.of(new Ingredient(beans.getId(), new BigDecimal("18")),
                            new Ingredient(milk.getId(), new BigDecimal("250"))))));
            rejects(() -> office.addDrink(manager, "latte", hot.getId(), 4, List.of(new Size("One", ONE,
                    List.of(new Ingredient(beans.getId(), ONE))))), "Duplicate menu name");
            check(latte.getSizes().size() == 2 && latte.isDrink(), "Drink with sizes");
            office.setPrice(manager, latte.getId(), "Large", new BigDecimal("75"));
            rejects(() -> office.setPrice(manager, latte.getId(), "Huge", ONE), "Unknown size");
            check(office.products(manager).stream().filter(p -> p.getId().equals(latte.getId())).findFirst().orElseThrow()
                    .getSizes().get(1).getPrice().compareTo(new BigDecimal("75")) == 0, "Size price changed");

            // The till sees the new menu
            var catalog = store.catalog(lina);
            check(catalog.getMenu().isProductAvailable(latte.getId()) && catalog.getMenu().isProductAvailable(croissant.getId()),
                    "Till shows new items");
            Cart cart = new Cart();
            cart.add(new Cart.Line(latte.getId(), "V2", Map.of(), 1, ""));
            cart.add(new Cart.Line(croissant.getId(), null, Map.of(), 2, ""));
            Receipt receipt = store.checkout(lina, cart, new CashPayment(new BigDecimal("200")));
            check(receipt.getTotal().compareTo(new BigDecimal("155")) == 0
                    && receipt.getStoreName().equals("Bean There"), "Sale uses new prices and shop name");
            check(office.stock(manager).stream().filter(s -> s.getId().equals(milk.getId())).findFirst().orElseThrow()
                    .getOnHand().compareTo(new BigDecimal("3750")) == 0, "Milk deducted");

            office.setAvailable(manager, croissant.getId(), false);
            check(!store.catalog(lina).getMenu().isProductAvailable(croissant.getId()), "Hidden from till");
            office.setAvailable(manager, croissant.getId(), true);

            // Owner approves their own refund once the drink is handed over
            int ticket = store.kitchenBoard(barista).getFirst().getTicketId();
            store.advanceTicket(barista, ticket, OrderStatus.PAID);
            store.advanceTicket(barista, ticket, OrderStatus.PREPARING);
            store.advanceTicket(lina, ticket, OrderStatus.READY);
            int croissantLine = receipt.getItems().stream().filter(i -> i.getProductName().equals("Croissant"))
                    .findFirst().orElseThrow().getSaleLineId();
            var quote = store.quoteRefund(owner, receipt.getReceiptNumber(), Map.of(croissantLine, ONE), "Burnt");
            rejects(() -> store.refund(manager, store.quoteRefund(manager, receipt.getReceiptNumber(),
                    Map.of(croissantLine, ONE), "Burnt"), "sami", SECRET.toCharArray(), true),
                    "Manager still needs a second person");
            check(store.refund(owner, quote, "nour", SECRET.toCharArray(), true).getApproverId() == 1,
                    "Owner approves own refund");

            // Deactivated staff are locked out
            office.deactivate(manager, cashierView.getId());
            rejects(() -> store.login("lina", "lina-new-pass".toCharArray()), "Deactivated cashier signs in");

            // Everything is on disk
            AppState saved = new FileDataStore(folder).load();
            check(saved.getEmployees().size() == 4 && saved.getCategories().size() == 4
                    && saved.getStockItems().size() == 3 && saved.getProducts().size() == 2
                    && saved.getCoffeeShop().getName().equals("Bean There"), "Saved to disk");
            check(saved.getStockMovements().stream().filter(m -> m.getType() == MovementType.PURCHASE).count() == 4,
                    "Deliveries recorded");
            check(saved.validateReferences(), "Saved data is consistent");
            StaffSession reopened = new LiveStore(new StateCoordinator(new FileDataStore(folder)))
                    .login("omar", SECRET.toCharArray());
            check(reopened.getRole().equals("BARISTA"), "New staff sign in after a restart");

            System.out.println("Back office checks passed (" + passed + ")");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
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
