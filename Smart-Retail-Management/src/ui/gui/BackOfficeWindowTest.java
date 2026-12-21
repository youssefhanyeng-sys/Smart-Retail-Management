package ui.gui;

import authentication_and_security.StaffAdministration.Role;
import inventory.MeasurementUnit;
import payment.CashPayment;
import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import receipt.Receipt;
import store.Cart;
import ui.StoreSetup;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** A new store set up in the window: shop details, categories, stock, menu and a cashier who then sells. */
public final class BackOfficeWindowTest {
    private static final String SECRET = "office-window-secret";
    private static final String CASHIER_SECRET = "cashier-window-secret";
    private static MainFrame frame;

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Run BackOfficeWindowTest with a display to check the back-office screens");
            return;
        }
        Path root = Files.createTempDirectory("smart-coffee-office-window");
        try {
            Path folder = root.resolve("shop");
            StateCoordinator state = new StateCoordinator(new FileDataStore(folder));
            new StoreSetup(state, true).save(StoreSetup.parse("EGP", "7:00", "24:00", "0", "10", "2", "", false));
            StoreSetup setup = new StoreSetup(state, false);
            setup.liveStore().createOwner("Nour Owner", "010", "nour@example.test", "nour", SECRET.toCharArray());
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(setup, setup.currentSettings(), prompt -> true);
                frame.setAutoRequestFocus(false);
                frame.setLocation(-10000, -10000);
                frame.setVisible(true);
                frame.showScreen("employees");
                check(visible("HOME"), "Staff screen open without sign-in");
            });
            signIn("nour", SECRET, "TODAY");
            SwingUtilities.invokeAndWait(() -> {
                for (String link : List.of("Today", "Menu setup", "Stock", "Suppliers", "Staff", "Staff shifts",
                        "Reports", "Shop details"))
                    check(button(link).isVisible(), "Owner sees " + link);

                frame.showScreen("settings");
                SettingsScreen shop = screen(SettingsScreen.class);
                check(shop.status.getText().contains("Add the shop's details"), "Shop details prompt");
                shop.shopName.setText("Bean There");
                shop.address.setText("1 Nile St, Cairo");
                shop.phone.setText("0100 000 0000");
                shop.email.setText("not-an-email");
                click(shop, "Save shop details");
                check(shop.status.getText().startsWith("Email:"), "Bad email names the field");
                shop.email.setText("hello@beanthere.test");
                click(shop, "Save shop details");
                check(shop.status.getText().contains("Shop details saved"), "Shop details saved");

                frame.showScreen("products");
                ProductManagementScreen menu = screen(ProductManagementScreen.class);
                check(menu.forms.getSelectedIndex() == 2, "Empty menu opens on categories");
                click(menu, "Add starter categories");
                check(menu.status.getText().contains("Hot drinks"), "Starter categories added");

                frame.showScreen("inventory");
                InventoryManagementScreen stock = screen(InventoryManagementScreen.class);
                addStock(stock, "Coffee beans", MeasurementUnit.GRAM, "200", "2000", false);
                addStock(stock, "Croissants", MeasurementUnit.PIECE, "2", "20", true);
                check(stock.stockTable.getRowCount() == 2, "Two stock items");
                deliver(stock, "Coffee beans", "1000", "0.8", "");
                check(stock.status.getText().contains("Add the supplier first"), "Delivery needs a supplier");
                selectInventoryTab(stock, "Supplier");
                stock.supplierName.setText("Bean Co");
                stock.supplierPhone.setText("0100 111 2222");
                click(stock, "Add supplier");
                check(stock.status.getText().contains("Bean Co added"), "Supplier added: " + stock.status.getText());
                deliver(stock, "Coffee beans", "1000", "0.8", "");
                check(stock.status.getText().contains("Received 1000 g of Coffee beans"), "Beans received");
                deliver(stock, "Croissants", "10", "12", "");
                check(stock.status.getText().contains("Expiry date"), "Perishable without expiry refused");
                deliver(stock, "Croissants", "10", "12", "2099-01-01");
                check(stock.stockTable.getValueAt(1, 1).equals("10 pcs"), "Croissants on hand");

                frame.showScreen("products");
                menu.forms.setSelectedIndex(1);
                pick(menu.itemCategory, "Pastries");
                menu.itemName.setText("Croissant");
                menu.itemPrice.setText("40");
                pick(menu.itemStock, "Croissants (pcs)");
                click(menu, "Add item");
                check(menu.status.getText().contains("Added Croissant"), "Item added: " + menu.status.getText());
                menu.forms.setSelectedIndex(0);
                pick(menu.drinkCategory, "Hot drinks");
                menu.drinkName.setText("Latte");
                menu.setRecipeRow(0, "Small", "50", "Coffee beans", "18");
                menu.setRecipeRow(1, "Large", "65", "Coffee beans", "24");
                click(menu, "Add drink");
                check(menu.status.getText().contains("Added Latte"), "Drink added: " + menu.status.getText());
                check(menu.menuTable.getRowCount() == 2, "Two menu items");
                menu.selectName("Latte");
                pick(menu.priceSize, "Large");
                menu.newPrice.setText("70");
                click(menu, "Change price");
                check(menu.status.getText().contains("Latte Large"), "Size price changed");
                menu.selectName("Croissant");
                click(menu, "Hide from till");
                check(menu.status.getText().contains("hidden"), "Croissant hidden");

                frame.showScreen("employees");
                EmployeeManagementScreen staff = screen(EmployeeManagementScreen.class);
                staff.role.setSelectedItem(Role.CASHIER);
                staff.fullName.setText("Lina Cashier");
                staff.phone.setText("013");
                staff.email.setText("lina@example.test");
                staff.username.setText("lina");
                staff.password.setText(CASHIER_SECRET);
                staff.repeat.setText("mismatch-secret");
                click(staff, "Add staff member");
                check(staff.status.getText().contains("do not match"), "Password mismatch");
                staff.password.setText(CASHIER_SECRET);
                staff.repeat.setText(CASHIER_SECRET);
                click(staff, "Add staff member");
                check(staff.status.getText().contains("Lina Cashier was added"), "Cashier added: " + staff.status.getText());
                check(staff.staffTable.getRowCount() == 2, "Two staff");
                staff.select("nour");
                check(!staff.deactivate.isEnabled(), "Owner cannot deactivate themselves");
                button("Sign out").doClick();
            });
            signIn("lina", CASHIER_SECRET, "POS");
            SwingUtilities.invokeAndWait(() -> {
                check(!button("Staff").isVisible() && !button("Menu setup").isVisible(), "Cashier sees back office");
                LivePOSScreen till = screen(LivePOSScreen.class);
                till.receiptViewer = receipt -> { };
                till.openShift(CASHIER_SECRET.toCharArray(), BigDecimal.ZERO);
                String latte = productId(folder, "Latte");
                till.addLine(new Cart.Line(latte, "V2", Map.of(), 1, ""));
                Receipt receipt = till.checkout(new CashPayment(new BigDecimal("100")));
                check(receipt.getTotal().compareTo(new BigDecimal("70")) == 0
                        && receipt.getStoreName().equals("Bean There"), "Sale uses the new menu and shop name");
                frame.dispose();
            });
            AppState saved = new FileDataStore(folder).load();
            check(saved.getEmployees().size() == 2 && saved.getProducts().size() == 2 && saved.getStockItems().size() == 2
                    && saved.getCoffeeShop().getName().equals("Bean There") && saved.validateReferences(),
                    "Back office saved to disk");
            System.out.println("Back office window checks passed");
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame != null) frame.dispose(); });
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void selectInventoryTab(InventoryManagementScreen stock, String name) {
        var tabs = find(stock, javax.swing.JTabbedPane.class).getFirst();
        tabs.setSelectedIndex(tabs.indexOfTab(name));
    }

    private static void addStock(InventoryManagementScreen stock, String name, MeasurementUnit unit, String reorder,
                                 String target, boolean perishable) {
        selectInventoryTab(stock, "New item");
        stock.itemName.setText(name);
        stock.unit.setSelectedItem(unit);
        stock.reorder.setText(reorder);
        stock.target.setText(target);
        stock.perishable.setSelected(perishable);
        click(stock, "Add stock item");
        check(stock.status.getText().contains(name + " added"), "Stock item " + name + ": " + stock.status.getText());
    }

    private static int invoices;

    private static void deliver(InventoryManagementScreen stock, String name, String quantity, String cost,
                                String expiry) {
        selectInventoryTab(stock, "Delivery");
        pick(stock.deliveryItem, name + " (" + (name.equals("Croissants") ? "pcs" : "g") + ")");
        stock.quantity.setText(quantity);
        stock.unitCost.setText(cost);
        stock.expiry.setText(expiry);
        stock.invoice.setText("INV-" + (++invoices));
        click(stock, "Receive delivery");
    }

    private static String productId(Path folder, String name) {
        try {
            return new FileDataStore(folder).load().getProducts().stream().filter(p -> p.getName().equals(name))
                    .findFirst().orElseThrow().getProductId();
        } catch (Exception failure) {
            throw new AssertionError(failure);
        }
    }

    private static void signIn(String user, String secret, String landing) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.showScreen("login");
            JPanel login = card("LOGIN");
            find(login, JTextField.class).stream().filter(f -> !(f instanceof JPasswordField)).findFirst()
                    .orElseThrow().setText(user);
            find(login, JPasswordField.class).getFirst().setText(secret);
            click(login, "Sign in");
        });
        await(() -> visible(landing), user + " did not land on " + landing);
    }

    private static <T> void pick(JComboBox<T> box, String text) {
        for (int i = 0; i < box.getItemCount(); i++) {
            T item = box.getItemAt(i);
            String label = item instanceof store.BackOffice.SizeView size ? size.name() : String.valueOf(item);
            if (label.equals(text)) {
                box.setSelectedIndex(i);
                return;
            }
        }
        throw new AssertionError("No choice " + text);
    }

    private static <T extends Component> T screen(Class<T> type) {
        return find(frame, type).getFirst();
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) matches.add(type.cast(child));
            if (child instanceof Container nested) matches.addAll(find(nested, type));
        }
        return matches;
    }

    private static JPanel card(String name) {
        return find(frame, JPanel.class).stream().filter(p -> name.equals(p.getName())).findFirst().orElseThrow();
    }

    private static boolean visible(String name) { return card(name).isVisible(); }

    private static JButton button(String text) {
        return find(frame, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow();
    }

    private static void click(Container root, String text) {
        find(root, JButton.class).stream().filter(b -> text.equals(b.getText()) && b.isShowing() && b.isEnabled())
                .findFirst().orElseThrow(() -> new AssertionError("No button " + text)).doClick();
    }

    private static void await(BooleanSupplier condition, String message) throws Exception {
        var ready = new java.util.concurrent.atomic.AtomicBoolean();
        for (int i = 0; i < 400; i++) {
            SwingUtilities.invokeAndWait(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            Thread.sleep(25);
        }
        throw new AssertionError(message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
