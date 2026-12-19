package ui.console;

import authentication_and_security.StaffAdministration.Role;
import business_errors.BusinessException;
import inventory.MeasurementUnit;
import store.BackOffice;
import store.BackOffice.CategoryView;
import store.BackOffice.Ingredient;
import store.BackOffice.ProductView;
import store.BackOffice.ShopDetails;
import store.BackOffice.Size;
import store.BackOffice.StaffMember;
import store.BackOffice.StockView;
import store.StaffSession;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static authentication_and_security.Permission.*;
import static ui.console.StaffConsole.number;
import static ui.console.StaffConsole.read;
import static ui.console.StaffConsole.secret;
import static ui.console.StaffConsole.yes;

/** Console screens for staff accounts, the menu, stock deliveries and shop details. */
final class BackOfficeConsole {
    private final BackOffice office;
    private final String currency;

    BackOfficeConsole(BackOffice office, String currency) {
        this.office = office;
        this.currency = currency;
    }

    @FunctionalInterface
    private interface Step { void run() throws IOException; }

    /** Runs one action and reports a refusal without leaving the current screen. */
    private static void attempt(Step step) {
        try {
            step.run();
        } catch (NumberFormatException invalid) {
            System.out.println("Enter a number.");
        } catch (BusinessException | IllegalArgumentException | IllegalStateException | SecurityException refused) {
            System.out.println(refused.getMessage() + " Nothing was saved.");
        } catch (IOException failure) {
            System.out.println("Could not save. Check the data folder. Nothing was changed.");
        }
    }

    // ================= STAFF =================

    void staff(StaffSession session) {
        while (true) {
            List<StaffMember> staff = office.staff(session);
            for (int i = 0; i < staff.size(); i++) {
                StaffMember member = staff.get(i);
                System.out.printf("%d. %s | %s | %s | %s%n", i + 1, member, member.username(), member.phone(),
                        member.email());
            }
            String choice = read("1 Add staff | 2 Reset password | 3 Edit contact | 4 Deactivate | 0 Back > ");
            switch (choice) {
                case "1" -> attempt(() -> addStaff(session));
                case "2" -> attempt(() -> {
                    StaffMember member = pick(staff, "Staff number: ");
                    char[] password = newPassword();
                    if (password == null) return;
                    office.resetPassword(session, member.id(), password);
                    System.out.println("Password changed for " + member.fullName() + ".");
                });
                case "3" -> attempt(() -> {
                    StaffMember member = pick(staff, "Staff number: ");
                    office.updateContact(session, member.id(), keep("Full name", member.fullName()),
                            keep("Phone", member.phone()), keep("Email", member.email()));
                    System.out.println("Details saved.");
                });
                case "4" -> attempt(() -> {
                    StaffMember member = pick(staff, "Staff number: ");
                    if (!yes("Deactivate " + member.fullName() + "? They can no longer sign in. (y/n): ")) return;
                    office.deactivate(session, member.id());
                    System.out.println(member.fullName() + " is deactivated.");
                });
                case "0" -> { return; }
                default -> System.out.println("Select a listed option.");
            }
        }
    }

    private void addStaff(StaffSession session) throws IOException {
        List<Role> roles = session.allows(MANAGE_BUSINESS) ? List.of(Role.values())
                : List.of(Role.CASHIER, Role.BARISTA);
        for (int i = 0; i < roles.size(); i++) System.out.println((i + 1) + ". " + roles.get(i).label());
        Role role = pick(roles, "Role number: ");
        String name = read("Full name: ");
        String phone = read("Phone: ");
        String email = read("Email: ");
        String username = read("Username: ");
        char[] password = newPassword();
        if (password == null) return;
        try {
            StaffMember added = office.addStaff(session, role, name, phone, email, username, password);
            System.out.println("Added " + added + ". They sign in as " + added.username() + ".");
        } catch (BusinessException invalid) {
            if (invalid.getBusinessCode() == BusinessException.BusinessCode.INVALID_INPUT)
                throw new IllegalArgumentException("Check the name, phone and email (name@example.com).");
            throw invalid;
        }
    }

    private static char[] newPassword() {
        char[] password = secret("New password (8 or more characters): ");
        char[] again = secret("Repeat password: ");
        try {
            if (!Arrays.equals(password, again)) {
                System.out.println("The passwords do not match. Nothing was saved.");
                Arrays.fill(password, '\0');
                return null;
            }
            return password;
        } finally {
            Arrays.fill(again, '\0');
        }
    }

    private static String keep(String label, String current) {
        String typed = read(label + " [" + current + "]: ");
        return typed.isEmpty() ? current : typed;
    }

    // ================= MENU AND STOCK =================

    void catalog(StaffSession session) {
        while (true) {
            printCatalog(session);
            String choice = read("1 Add category | 2 Add starter categories | 3 Add stock item | 4 Receive delivery"
                    + " | 5 Add item sold by the piece | 6 Add drink | 7 Change price | 8 Hide or show item"
                    + " | 9 Remove item | 10 Add supplier | 11 Record waste | 0 Back > ");
            switch (choice) {
                case "1" -> attempt(() -> System.out.println("Added category "
                        + office.addCategory(session, read("Category name: ")) + "."));
                case "2" -> attempt(() -> {
                    List<String> added = office.addStarterCategories(session);
                    System.out.println(added.isEmpty() ? "The starter categories are already there."
                            : "Added " + String.join(", ", added) + ".");
                });
                case "3" -> attempt(() -> addStockItem(session));
                case "4" -> attempt(() -> receive(session));
                case "5" -> attempt(() -> addItem(session));
                case "6" -> attempt(() -> addDrink(session));
                case "7" -> attempt(() -> changePrice(session));
                case "8" -> attempt(() -> {
                    ProductView item = pickProduct(session);
                    office.setAvailable(session, item.id(), !item.available());
                    System.out.println(item.name() + (item.available() ? " is hidden from the till."
                            : " is back on the till."));
                });
                case "9" -> attempt(() -> {
                    ProductView item = pickProduct(session);
                    if (!yes("Remove " + item.name() + " from the menu? Old receipts keep it. (y/n): ")) return;
                    office.removeProduct(session, item.id());
                    System.out.println(item.name() + " was removed from the menu.");
                });
                case "10" -> attempt(() -> System.out.println("Added supplier " + office.addSupplier(session,
                        read("Company name: "), read("Contact person (optional): "), read("Phone: "),
                        read("Email (optional): "), read("Address (optional): ")) + "."));
                case "11" -> attempt(() -> {
                    StockView item = pickStock(session);
                    BigDecimal quantity = decimal("Quantity thrown away (" + BackOffice.unitLabel(item.unit()) + "): ");
                    office.recordWaste(session, item.id(), quantity, read("Reason: "));
                    System.out.println("Recorded " + quantity.toPlainString() + " "
                            + BackOffice.unitLabel(item.unit()) + " of " + item.name() + " as waste.");
                });
                case "0" -> { return; }
                default -> System.out.println("Select a listed option.");
            }
        }
    }

    private void printCatalog(StaffSession session) {
        List<CategoryView> categories = office.categories(session);
        System.out.println("Categories: " + (categories.isEmpty() ? "none yet (choose 2 for starter categories)"
                : String.join(", ", categories.stream().map(CategoryView::name).toList())));
        List<StockView> stock = office.stock(session);
        if (stock.isEmpty()) System.out.println("Stock: nothing yet (choose 3 to add a stock item)");
        for (StockView item : stock) {
            System.out.println("Stock | " + item.name() + " | " + item.onHand().toPlainString() + " "
                    + BackOffice.unitLabel(item.unit()) + (item.low() ? " | LOW, reorder at "
                    + item.reorderLevel().toPlainString() : ""));
        }
        List<ProductView> products = office.products(session);
        if (products.isEmpty()) System.out.println("Menu: empty (choose 5 or 6 to add items)");
        for (ProductView item : products) System.out.println("Menu | " + describe(item));
    }

    private String describe(ProductView item) {
        String price = item.sizes().isEmpty() ? money(item.price()) : String.join(", ", item.sizes().stream()
                .map(s -> s.name() + " " + money(s.price())).toList());
        return item.category() + " | " + item.name() + " | " + price + (item.available() ? "" : " | hidden");
    }

    private void addStockItem(StaffSession session) throws IOException {
        System.out.println("1. Grams (beans, sugar) | 2. Millilitres (milk, syrup) | 3. Pieces (croissants, cups)");
        MeasurementUnit unit = pick(List.of(MeasurementUnit.GRAM, MeasurementUnit.MILLILITER,
                MeasurementUnit.PIECE), "Unit number: ");
        String name = read("Stock item name: ");
        String label = BackOffice.unitLabel(unit);
        BigDecimal reorder = decimal("Reorder when at or below (" + label + "): ");
        BigDecimal target = decimal("Order up to (" + label + "): ");
        boolean perishable = yes("Does it expire? (y/n): ");
        StockView added = office.addStockItem(session, name, unit, reorder, target, perishable);
        System.out.println("Added " + added + ". Choose 4 to record a delivery.");
    }

    private void receive(StaffSession session) throws IOException {
        List<BackOffice.SupplierView> suppliers = office.suppliers(session).stream()
                .filter(BackOffice.SupplierView::active).toList();
        if (suppliers.isEmpty()) throw new IllegalArgumentException("Add a supplier first (choose 10).");
        BackOffice.SupplierView supplier = pick(suppliers, "Supplier number: ", true);
        String invoice = read("Invoice number: ");
        StockView item = pickStock(session);
        String label = BackOffice.unitLabel(item.unit());
        BigDecimal quantity = decimal("Quantity received (" + label + "): ");
        BigDecimal cost = decimal("Cost of one " + label + " in " + currency + ": ");
        LocalDate expiry = null;
        String typed = read("Expiry date (YYYY-MM-DD" + (item.perishable() ? "" : ", optional") + "): ");
        if (!typed.isEmpty()) {
            try {
                expiry = LocalDate.parse(typed);
            } catch (DateTimeParseException invalid) {
                throw new IllegalArgumentException("Expiry date: use YYYY-MM-DD, for example 2027-01-31.");
            }
        }
        office.receiveStock(session, supplier.id(), invoice, item.id(), quantity, cost, expiry);
        System.out.println("Received " + quantity.toPlainString() + " " + label + " of " + item.name() + ".");
    }

    private void addItem(StaffSession session) throws IOException {
        CategoryView category = pickCategory(session);
        String name = read("Item name: ");
        BigDecimal price = decimal("Price in " + currency + ": ");
        List<StockView> pieces = office.stock(session).stream().filter(s -> s.unit() == MeasurementUnit.PIECE)
                .toList();
        if (pieces.isEmpty())
            throw new IllegalArgumentException("Add a stock item counted in pieces first (choose 3).");
        System.out.println("Each sale takes one piece from:");
        StockView stock = pick(pieces, "Stock item number: ", true);
        ProductView added = office.addItem(session, name, category.id(), price, stock.id());
        System.out.println("Added " + describe(added) + ".");
    }

    private void addDrink(StaffSession session) throws IOException {
        CategoryView category = pickCategory(session);
        String name = read("Drink name: ");
        int minutes = number("Preparation minutes: ");
        List<StockView> stock = office.stock(session);
        if (stock.isEmpty()) throw new IllegalArgumentException("Add the ingredients as stock items first (choose 3).");
        List<Size> sizes = new ArrayList<>();
        do {
            String size = read("Size name (for example Small): ");
            BigDecimal price = decimal(size + " price in " + currency + ": ");
            List<Ingredient> recipe = new ArrayList<>();
            System.out.println("Recipe for " + size + ":");
            do {
                StockView item = pick(stock, "Ingredient number: ", true);
                recipe.add(new Ingredient(item.id(), decimal("Amount of " + item.name() + " ("
                        + BackOffice.unitLabel(item.unit()) + "): ")));
            } while (yes("Add another ingredient? (y/n): "));
            sizes.add(new Size(size, price, recipe));
        } while (yes("Add another size? (y/n): "));
        ProductView added = office.addDrink(session, name, category.id(), minutes, sizes);
        System.out.println("Added " + describe(added) + ".");
    }

    private void changePrice(StaffSession session) throws IOException {
        ProductView item = pickProduct(session);
        String size = null;
        if (item.sizes().size() > 1) {
            for (int i = 0; i < item.sizes().size(); i++)
                System.out.println((i + 1) + ". " + item.sizes().get(i).name() + " | " + money(item.sizes().get(i).price()));
            size = pick(item.sizes(), "Size number: ").name();
        }
        BigDecimal price = decimal("New price in " + currency + ": ");
        office.setPrice(session, item.id(), size, price);
        System.out.println("Price saved.");
    }

    private CategoryView pickCategory(StaffSession session) {
        List<CategoryView> categories = office.categories(session);
        if (categories.isEmpty()) throw new IllegalArgumentException("Add a category first (choose 1 or 2).");
        return pick(categories, "Category number: ", true);
    }

    private StockView pickStock(StaffSession session) {
        List<StockView> stock = office.stock(session);
        if (stock.isEmpty()) throw new IllegalArgumentException("Add a stock item first (choose 3).");
        return pick(stock, "Stock item number: ", true);
    }

    private ProductView pickProduct(StaffSession session) {
        List<ProductView> products = office.products(session);
        if (products.isEmpty()) throw new IllegalArgumentException("The menu is empty.");
        return pick(products, "Menu item number: ", true);
    }

    // ================= SHOP DETAILS =================

    void shopDetails(StaffSession session) {
        ShopDetails current = office.shopDetails(session);
        System.out.println(current.name().isEmpty() ? "No shop details yet. They are printed on receipts."
                : current.name() + " | " + current.address() + " | " + current.phone() + " | " + current.email());
        if (!yes("Edit the shop details? (y/n): ")) return;
        attempt(() -> {
            office.saveShopDetails(session, new ShopDetails(keep("Shop name", current.name()),
                    keep("Address", current.address()), keep("Phone", current.phone()),
                    keep("Email", current.email())));
            System.out.println("Shop details saved. New receipts use them.");
        });
    }

    // ================= INPUT =================

    private static <T> T pick(List<T> items, String prompt) {
        return pick(items, prompt, false);
    }

    private static <T> T pick(List<T> items, String prompt, boolean list) {
        if (list) for (int i = 0; i < items.size(); i++) System.out.println((i + 1) + ". " + items.get(i));
        int choice = number(prompt);
        if (choice < 1 || choice > items.size()) throw new IllegalArgumentException("No such number.");
        return items.get(choice - 1);
    }

    private static BigDecimal decimal(String prompt) {
        String typed = read(prompt);
        try {
            return new BigDecimal(typed);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("\"" + typed + "\" is not a number.");
        }
    }

    private String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString() + " " + currency;
    }
}
