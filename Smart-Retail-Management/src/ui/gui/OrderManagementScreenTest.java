package ui.gui;

import authentication_and_security.Permission;
import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import order.Order;
import order.OrderStatus;
import payment.CashPayment;
import product.MenuItem;
import ui.console.DemoShop;
import util.IdGenerator;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class OrderManagementScreenTest {
    private static final BigDecimal CASH = BigDecimal.valueOf(200);

    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(OrderManagementScreenTest::run);
        System.out.println("Order management checks passed");
    }

    private static void run() {
        var ids = new IdGenerator();
        var customers = new CustomerManager(ids);
        var shop = new DemoShop(ids, new LoyaltyService(customers, ids));
        var access = new AtomicBoolean(true);
        var session = new ScreenController.Session() {
            public boolean signedIn() { return true; }
            public boolean allows(Permission permission) {
                return access.get() && permission == Permission.PROCESS_SALE;
            }
            public void logout() { access.set(false); }
        };
        var controller = new ScreenController(false, true, session, message -> {});
        var pos = new POSScreen(shop, customers, controller);
        var opened = new AtomicInteger();
        var screen = new OrderManagementScreen(controller, pos::orderHistory, pos::cancelDraft,
                opened::set, id -> { throw new AssertionError("Unauthorized return"); });
        controller.register(ScreenController.Screen.HOME, () -> {});
        controller.register(ScreenController.Screen.POS, pos::refresh);
        controller.register(ScreenController.Screen.RECEIPTS, () -> {});
        controller.register(ScreenController.Screen.ORDERS, screen::displayRecords);
        controller.start();
        controller.navigateTo("orders");
        var list = find(screen, JList.class).getFirst();
        var details = find(screen, JTextArea.class).getFirst();
        var query = find(screen, JTextField.class).getFirst();
        var filters = find(screen, JComboBox.class);
        check(list.getModel().getSize() == 0 && !details.isEditable(), "Empty POS draft listed");
        check(!button(screen, "Cancel draft").isEnabled(), "Empty draft actionable");

        var coffee = (MenuItem) shop.menu().getAvailableProducts().getFirst();
        var abandoned = drink(shop, coffee, "Alex");
        shop.cancelDraft(abandoned);
        reject(() -> shop.cancelDraft(abandoned));
        var paid = drink(shop, coffee, "Alex");
        var receipt = shop.pay(paid, new CashPayment(CASH));
        check(receipt.getReceiptNumber() != paid.getOrderNumber(), "Distinct identifiers required");
        reject(() -> shop.cancelDraft(paid));
        reject(() -> pos.cancelDraft(paid.getOrderId()));
        var snapshot = shop.orderHistory(null);
        check(snapshot.size() == 2 && snapshot.getLast().status() == OrderStatus.CANCELLED, "Cancelled history");
        reject(snapshot::clear);
        reject(snapshot.getFirst().lines()::clear);
        coffee.setName("Changed name");
        controller.refreshCurrentScreen();
        check(details.getText().contains("Coffee") && details.getText().contains("No sugar"),
                "Historical product or instructions changed");
        check(!button(screen, "Open kitchen").isEnabled(), "Cashier has kitchen access");
        check(!button(screen, "Cancel draft").isEnabled(), "Paid order cancellable");
        button(screen, "View receipt").doClick(0);
        check(opened.get() == receipt.getReceiptNumber(), "Wrong receipt linked");

        filters.getLast().setSelectedItem("Pickup name");
        query.setText("aLeX");
        query.postActionEvent();
        check(list.getModel().getSize() == 2, "Same-name filter");
        filters.getFirst().setSelectedItem("CANCELLED");
        check(list.getModel().getSize() == 1 && details.getText().contains("No charge"), "Cancelled filter");
        button(screen, "Show all").doClick(0);
        query.setText(Integer.toString(receipt.getReceiptNumber()));
        query.postActionEvent();
        check(list.getModel().getSize() == 0 && !button(screen, "View receipt").isEnabled(), "Order/receipt mixup");
        filters.getLast().setSelectedItem("Receipt #");
        query.postActionEvent();
        check(list.getModel().getSize() == 1 && details.getText().contains("Receipt #1"), "Receipt filter");
        shop.advance(shop.preparationBoard().getFirst().ticketId(), OrderStatus.PAID);
        controller.refreshCurrentScreen();
        check(snapshot.getFirst().status() == OrderStatus.PAID && details.getText().contains("Paid"),
                "Snapshot changed after kitchen update");
        check(((DemoShop.OrderView) list.getSelectedValue()).status() == OrderStatus.PREPARING, "Stale order");
        access.set(false);
        opened.set(0);
        button(screen, "View receipt").doClick(0);
        check(opened.get() == 0 && controller.currentScreen() == ScreenController.Screen.HOME,
                "Revoked receipt access");
        check(list.getModel().getSize() == 0 && !details.getText().contains("Alex"), "Visible private order");
        controller.close();
    }

    private static Order drink(DemoShop shop, MenuItem coffee, String pickup) {
        var draft = shop.draft(Customer.guest(pickup));
        shop.addLine(draft, coffee.getProductId(), 1, "No sugar", coffee.getAvailableVariants().getFirst(), List.of());
        return draft;
    }

    private static JButton button(Container root, String name) {
        return find(root, JButton.class).stream().filter(b -> name.equals(b.getText())).findFirst().orElseThrow();
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) matches.add(type.cast(child));
            if (child instanceof Container nested) matches.addAll(find(nested, type));
        }
        return matches;
    }

    private static void reject(Runnable action) {
        try { action.run(); }
        catch (IllegalStateException | UnsupportedOperationException expected) { return; }
        throw new AssertionError("Invalid operation accepted");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
