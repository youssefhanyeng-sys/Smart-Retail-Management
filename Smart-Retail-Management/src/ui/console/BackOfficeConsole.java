package ui.console;

import authentication_and_security.StaffAdministration.Role;
import business_errors.BusinessException;
import inventory.MeasurementUnit;
import store.BackOffice.CategoryView;
import store.BackOffice.Ingredient;
import store.BackOffice.ProductView;
import store.BackOffice.ShopDetails;
import store.BackOffice.Size;
import store.BackOffice.SizeView;
import store.BackOffice.StaffMember;
import store.BackOffice.StockView;
import store.BackOffice;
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

    private interface Step { void run() throws IOException; }

    /** Runs one action and reports a refusal without leaving the current screen. */
    private static void attempt(Step step) {
        try {
            step.run();
        } catch (NumberFormatException invalid) {
            System.out.println("Enter a number.");
        } catch (BusinessException refused) {
            System.out.println(refused.getMessage() + " Nothing was saved.");
        } catch (IllegalArgumentException refused) {
            System.out.println(refused.getMessage() + " Nothing was saved.");
        } catch (IllegalStateException refused) {
            System.out.println(refused.getMessage() + " Nothing was saved.");
        } catch (SecurityException refused) {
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
                System.out.printf("%d. %s | %s | %s | %s%n", i + 1, member, member.getUsername(), member.getPhone(),
                        member.getEmail());
            }
            String choice = read("1 Add staff | 2 Reset password | 3 Edit contact | 4 Deactivate | 0 Back > ");
            switch (choice) {
                case "1":
                    attempt(() -> addStaff(session));
                    break;
                case "2":
                    attempt(() -> resetPassword(session, staff));
                    break;
                case "3":
                    attempt(() -> editContact(session, staff));
                    break;
                case "4":
                    attempt(() -> deactivate(session, staff));
                    break;
                case "0":
                    return;
                default:
                    System.out.println("Select a listed option.");
                    break;
            }
        }
    }

    private void resetPassword(StaffSession session, List<StaffMember> staff) throws IOException {
        StaffMember member = staff.get(pick("Staff number: ", staff.size()));
        char[] password = newPassword();
        if (password == null) return;
        office.resetPassword(session, member.getId(), password);
        System.out.println("Password changed for " + member.getFullName() + ".");
    }

    private void editContact(StaffSession session, List<StaffMember> staff) throws IOException {
        StaffMember member = staff.get(pick("Staff number: ", staff.size()));
        office.updateContact(session, member.getId(), keep("Full name", member.getFullName()),
                keep("Phone", member.getPhone()), keep("Email", member.getEmail()));
        System.out.println("Details saved.");
    }

    private void deactivate(StaffSession session, List<StaffMember> staff) throws IOException {
        StaffMember member = staff.get(pick("Staff number: ", staff.size()));
        if (!yes("Deactivate " + member.getFullName() + "? They can no longer sign in. (y/n): ")) return;
        office.deactivate(session, member.getId());
        System.out.println(member.getFullName() + " is deactivated.");
    }

    private void addStaff(StaffSession session) throws IOException {
        List<Role> roles = session.allows(MANAGE_BUSINESS) ? List.of(Role.values())
                : List.of(Role.CASHIER, Role.BARISTA);
        for (int i = 0; i < roles.size(); i++) System.out.println((i + 1) + ". " + roles.get(i).label());
        Role role = roles.get(pick("Role number: ", roles.size()));
        String name = read("Full name: ");
        String phone = read("Phone: ");
        String email = read("Email: ");
        String username = read("Username: ");
        char[] password = newPassword();
        if (password == null) return;
        try {
            StaffMember added = office.addStaff(session, role, name, phone, email, username, password);
            System.out.println("Added " + added + ". They sign in as " + added.getUsername() + ".");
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
                case "1":
                    attempt(() -> System.out.println("Added category "
                        + office.addCategory(session, read("Category name: ")) + "."));
                    break;
                case "2":
                    attempt(() -> addStarterCategories(session));
                    break;
                case "3":
                    attempt(() -> addStockItem(session));
                    break;
                case "4":
                    attempt(() -> receive(session));
                    break;
                case "5":
                    attempt(() -> addItem(session));
                    break;
                case "6":
                    attempt(() -> addDrink(session));
                    break;
                case "7":
                    attempt(() -> changePrice(session));
                    break;
                case "8":
                    attempt(() -> changeAvailability(session));
                    break;
                case "9":
                    attempt(() -> removeItem(session));
                    break;
                case "10":
                    attempt(() -> System.out.println("Added supplier " + office.addSupplier(session,
                        read("Company name: "), read("Contact person (optional): "), read("Phone: "),
                        read("Email (optional): "), read("Address (optional): ")) + "."));
                    break;
                case "11":
                    attempt(() -> recordWaste(session));
                    break;
                case "0":
                    return;
                default:
                    System.out.println("Select a listed option.");
                    break;
            }
        }
    }

    private void printCatalog(StaffSession session) {
        List<CategoryView> categories = office.categories(session);
        List<String> names = new ArrayList<>();
        for (CategoryView category : categories) {
            names.add(category.getName());
        }
        System.out.println("Categories: " + (names.isEmpty() ? "none yet (choose 2 for starter categories)"
                : String.join(", ", names)));
        List<StockView> stock = office.stock(session);
        if (stock.isEmpty()) System.out.println("Stock: nothing yet (choose 3 to add a stock item)");
        for (StockView item : stock) {
            System.out.println("Stock | " + item.getName() + " | " + item.getOnHand().toPlainString() + " "
                    + BackOffice.unitLabel(item.getUnit()) + (item.low() ? " | LOW, reorder at "
                    + item.getReorderLevel().toPlainString() : ""));
        }
        List<ProductView> products = office.products(session);
        if (products.isEmpty()) System.out.println("Menu: empty (choose 5 or 6 to add items)");
        for (ProductView item : products) System.out.println("Menu | " + describe(item));
    }

    private String describe(ProductView item) {
        List<String> prices = new ArrayList<>();
        for (SizeView size : item.getSizes()) {
            prices.add(size.getName() + " " + money(size.getPrice()));
        }
        String price = item.getSizes().isEmpty() ? money(item.getPrice()) : String.join(", ", prices);
        return item.getCategory() + " | " + item.getName() + " | " + price + (item.isAvailable() ? "" : " | hidden");
    }

    private void addStarterCategories(StaffSession session) throws IOException {
        List<String> added = office.addStarterCategories(session);
        System.out.println(added.isEmpty() ? "The starter categories are already there."
                : "Added " + String.join(", ", added) + ".");
    }

    private void changeAvailability(StaffSession session) throws IOException {
        ProductView item = pickProduct(session);
        office.setAvailable(session, item.getId(), !item.isAvailable());
        System.out.println(item.getName() + (item.isAvailable() ? " is hidden from the till."
                : " is back on the till."));
    }

    private void removeItem(StaffSession session) throws IOException {
        ProductView item = pickProduct(session);
        if (!yes("Remove " + item.getName() + " from the menu? Old receipts keep it. (y/n): ")) return;
        office.removeProduct(session, item.getId());
        System.out.println(item.getName() + " was removed from the menu.");
    }

    private void recordWaste(StaffSession session) throws IOException {
        StockView item = pickStock(session);
        BigDecimal quantity = decimal("Quantity thrown away (" + BackOffice.unitLabel(item.getUnit()) + "): ");
        office.recordWaste(session, item.getId(), quantity, read("Reason: "));
        System.out.println("Recorded " + quantity.toPlainString() + " "
                + BackOffice.unitLabel(item.getUnit()) + " of " + item.getName() + " as waste.");
    }

    private void addStockItem(StaffSession session) throws IOException {
        System.out.println("1. Grams (beans, sugar) | 2. Millilitres (milk, syrup) | 3. Pieces (croissants, cups)");
        List<MeasurementUnit> units = List.of(MeasurementUnit.GRAM, MeasurementUnit.MILLILITER,
                MeasurementUnit.PIECE);
        MeasurementUnit unit = units.get(pick("Unit number: ", units.size()));
        String name = read("Stock item name: ");
        String label = BackOffice.unitLabel(unit);
        BigDecimal reorder = decimal("Reorder when at or below (" + label + "): ");
        BigDecimal target = decimal("Order up to (" + label + "): ");
        boolean perishable = yes("Does it expire? (y/n): ");
        StockView added = office.addStockItem(session, name, unit, reorder, target, perishable);
        System.out.println("Added " + added + ". Choose 4 to record a delivery.");
    }

    private void receive(StaffSession session) throws IOException {
        List<BackOffice.SupplierView> suppliers = new ArrayList<>();
        for (BackOffice.SupplierView supplierView : office.suppliers(session)) {
            if (supplierView.isActive()) {
                suppliers.add(supplierView);
            }
        }
        if (suppliers.isEmpty()) throw new IllegalArgumentException("Add a supplier first (choose 10).");
        for (int i = 0; i < suppliers.size(); i++) System.out.println((i + 1) + ". " + suppliers.get(i));
        BackOffice.SupplierView supplier = suppliers.get(pick("Supplier number: ", suppliers.size()));
        String invoice = read("Invoice number: ");
        StockView item = pickStock(session);
        String label = BackOffice.unitLabel(item.getUnit());
        BigDecimal quantity = decimal("Quantity received (" + label + "): ");
        BigDecimal cost = decimal("Cost of one " + label + " in " + currency + ": ");
        LocalDate expiry = null;
        String typed = read("Expiry date (YYYY-MM-DD" + (item.isPerishable() ? "" : ", optional") + "): ");
        if (!typed.isEmpty()) {
            try {
                expiry = LocalDate.parse(typed);
            } catch (DateTimeParseException invalid) {
                throw new IllegalArgumentException("Expiry date: use YYYY-MM-DD, for example 2027-01-31.");
            }
        }
        office.receiveStock(session, supplier.getId(), invoice, item.getId(), quantity, cost, expiry);
        System.out.println("Received " + quantity.toPlainString() + " " + label + " of " + item.getName() + ".");
    }

    private void addItem(StaffSession session) throws IOException {
        CategoryView category = pickCategory(session);
        String name = read("Item name: ");
        BigDecimal price = decimal("Price in " + currency + ": ");
        List<StockView> pieces = new ArrayList<>();
        for (StockView stockView : office.stock(session)) {
            if (stockView.getUnit() == MeasurementUnit.PIECE) {
                pieces.add(stockView);
            }
        }
        if (pieces.isEmpty())
            throw new IllegalArgumentException("Add a stock item counted in pieces first (choose 3).");
        System.out.println("Each sale takes one piece from:");
        for (int i = 0; i < pieces.size(); i++) System.out.println((i + 1) + ". " + pieces.get(i));
        StockView stock = pieces.get(pick("Stock item number: ", pieces.size()));
        ProductView added = office.addItem(session, name, category.getId(), price, stock.getId());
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
                for (int i = 0; i < stock.size(); i++) System.out.println((i + 1) + ". " + stock.get(i));
                StockView item = stock.get(pick("Ingredient number: ", stock.size()));
                recipe.add(new Ingredient(item.getId(), decimal("Amount of " + item.getName() + " ("
                        + BackOffice.unitLabel(item.getUnit()) + "): ")));
            } while (yes("Add another ingredient? (y/n): "));
            sizes.add(new Size(size, price, recipe));
        } while (yes("Add another size? (y/n): "));
        ProductView added = office.addDrink(session, name, category.getId(), minutes, sizes);
        System.out.println("Added " + describe(added) + ".");
    }

    private void changePrice(StaffSession session) throws IOException {
        ProductView item = pickProduct(session);
        String size = null;
        if (item.getSizes().size() > 1) {
            for (int i = 0; i < item.getSizes().size(); i++)
                System.out.println((i + 1) + ". " + item.getSizes().get(i).getName() + " | " + money(item.getSizes().get(i).getPrice()));
            size = item.getSizes().get(pick("Size number: ", item.getSizes().size())).getName();
        }
        BigDecimal price = decimal("New price in " + currency + ": ");
        office.setPrice(session, item.getId(), size, price);
        System.out.println("Price saved.");
    }

    private CategoryView pickCategory(StaffSession session) {
        List<CategoryView> categories = office.categories(session);
        if (categories.isEmpty()) throw new IllegalArgumentException("Add a category first (choose 1 or 2).");
        for (int i = 0; i < categories.size(); i++) System.out.println((i + 1) + ". " + categories.get(i));
        return categories.get(pick("Category number: ", categories.size()));
    }

    private StockView pickStock(StaffSession session) {
        List<StockView> stock = office.stock(session);
        if (stock.isEmpty()) throw new IllegalArgumentException("Add a stock item first (choose 3).");
        for (int i = 0; i < stock.size(); i++) System.out.println((i + 1) + ". " + stock.get(i));
        return stock.get(pick("Stock item number: ", stock.size()));
    }

    private ProductView pickProduct(StaffSession session) {
        List<ProductView> products = office.products(session);
        if (products.isEmpty()) throw new IllegalArgumentException("The menu is empty.");
        for (int i = 0; i < products.size(); i++) System.out.println((i + 1) + ". " + products.get(i));
        return products.get(pick("Menu item number: ", products.size()));
    }

    // ================= SHOP DETAILS =================

    void shopDetails(StaffSession session) {
        ShopDetails current = office.shopDetails(session);
        System.out.println(current.getName().isEmpty() ? "No shop details yet. They are printed on receipts."
                : current.getName() + " | " + current.getAddress() + " | " + current.getPhone() + " | " + current.getEmail());
        if (!yes("Edit the shop details? (y/n): ")) return;
        attempt(() -> {
            office.saveShopDetails(session, new ShopDetails(keep("Shop name", current.getName()),
                    keep("Address", current.getAddress()), keep("Phone", current.getPhone()),
                    keep("Email", current.getEmail())));
            System.out.println("Shop details saved. New receipts use them.");
        });
    }

    // ================= INPUT =================

    /** Asks for a number from 1 to {@code count} and returns its place in the list, from 0. */
    private static int pick(String prompt, int count) {
        int choice = number(prompt);
        if (choice < 1 || choice > count) throw new IllegalArgumentException("No such number.");
        return choice - 1;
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
