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

public final class KitchenScreenTest {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(KitchenScreenTest::exerciseBoard);
        System.out.println("Kitchen board checks passed");
    }

    private static void exerciseBoard() {
        IdGenerator ids = new IdGenerator();
        DemoShop shop = new DemoShop(ids, new LoyaltyService(new CustomerManager(ids), ids));
        AtomicBoolean allowed = new AtomicBoolean(true);
        List<String> errors = new ArrayList<>();
        ScreenController.Session staff = new ScreenController.Session() {
            public boolean signedIn() { return true; }
            public boolean allows(Permission p) { return allowed.get() && p == Permission.PREPARE_ORDER; }
            public void logout() { allowed.set(false); }
        };
        ScreenController controller = new ScreenController(false, true, staff, errors::add);
        KitchenScreen board = new KitchenScreen(shop, controller);
        controller.register(ScreenController.Screen.HOME, () -> {});
        controller.register(ScreenController.Screen.KITCHEN, board::refresh);
        controller.start();
        controller.navigateTo("kitchen");
        check(find(board, JTextArea.class).isEmpty(), "Empty board");

        Order first = drink(shop, "Sam", "No sugar");
        Order second = drink(shop, "Sam", "Extra hot");
        shop.pay(first, new CashPayment(BigDecimal.valueOf(100)));
        shop.pay(second, new CashPayment(BigDecimal.valueOf(100)));
        String sales = shop.report();
        button(board, "Refresh queue").doClick(0);
        var text = find(board, JTextArea.class);
        check(text.size() == 2 && text.getFirst().getText().contains("No sugar")
                && text.getLast().getText().contains("Extra hot"), "Queue order and notes");
        JButton stale = button(board, "Start preparation");
        int id = shop.preparationBoard().getFirst().ticketId();
        shop.advance(id, OrderStatus.PAID);
        stale.doClick(0);
        check(first.getStatus() == OrderStatus.PREPARING && errors.size() == 1, "Stale click skipped a step");
        JButton ready = button(board, "Mark ready");
        controller.navigateTo("home");
        ready.doClick(0);
        check(first.getStatus() == OrderStatus.PREPARING, "Hidden action changed order");
        controller.navigateTo("kitchen");
        JButton start = button(board, "Start preparation");
        start.doClick(0);
        start.doClick(0);
        check(second.getStatus() == OrderStatus.PREPARING, "Double start");
        button(board, "Mark ready").doClick(0);
        check(first.getStatus() == OrderStatus.READY && second.getStatus() == OrderStatus.PREPARING,
                "Same pickup name changed wrong ticket");
        JButton delivery = button(board, "Mark delivered");
        allowed.set(false);
        delivery.doClick(0);
        check(first.getStatus() == OrderStatus.READY, "Revoked permission accepted");
        check(controller.currentScreen() == ScreenController.Screen.HOME, "Restricted board visible");
        allowed.set(true);
        controller.navigateTo("kitchen");
        button(board, "Mark delivered").doClick(0);
        check(first.getStatus() == OrderStatus.COMPLETED && shop.preparationBoard().size() == 1,
                "Delivery removed wrong ticket");
        button(board, "Mark ready").doClick(0);
        button(board, "Mark delivered").doClick(0);
        check(find(board, JTextArea.class).isEmpty() && shop.preparationBoard().isEmpty(), "Empty after delivery");
        check(sales.equals(shop.report()), "Kitchen altered sales");
        controller.close();
    }

    private static Order drink(DemoShop shop, String name, String instructions) {
        var drink = (MenuItem) shop.menu().getAvailableProducts().getFirst();
        Order order = shop.draft(Customer.guest(name));
        shop.addLine(order, drink.getProductId(), 1, instructions, drink.getAvailableVariants().getFirst(), List.of());
        return order;
    }

    private static JButton button(Container root, String text) {
        return find(root, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst()
                .orElseThrow(() -> new AssertionError("Missing action " + text));
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) result.add(type.cast(child));
            if (child instanceof Container nested) result.addAll(find(nested, type));
        }
        return result;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
