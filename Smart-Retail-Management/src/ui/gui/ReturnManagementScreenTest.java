package ui.gui;

import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import authentication_and_security.Permission;
import payment.CashPayment;
import product.MenuItem;
import ui.console.DemoShop;
import util.IdGenerator;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public class ReturnManagementScreenTest {
    public static void main(String[] args) throws Exception {
        SwingUtilities.invokeAndWait(ReturnManagementScreenTest::checkScreen);
        System.out.println("Return management checks passed");
    }

    private static void checkScreen() {
        var ids = new IdGenerator();
        var shop = new DemoShop(ids, new LoyaltyService(new CustomerManager(ids), ids));
        var allowed = new AtomicBoolean(false);
        var session = new ScreenController.Session() {
            public boolean signedIn() { return true; }
            public boolean allows(Permission p) {
                return p == Permission.PROCESS_SALE || (p == Permission.PROCESS_REFUND && allowed.get());
            }
            public void logout() { allowed.set(false); }
        };
        var controller = new ScreenController(false, true, session, message -> {});
        var screen = new ReturnManagementScreen(shop, controller);
        controller.register(ScreenController.Screen.HOME, () -> {});
        controller.register(ScreenController.Screen.RETURNS, screen::displayRecords);
        controller.start();
        controller.navigateTo("returns");
        check(controller.currentScreen() == ScreenController.Screen.HOME, "Sale permission alone granted refunds");
        allowed.set(true);
        controller.navigateTo("returns");
        var review = find(screen, JButton.class).stream().filter(b -> "Review refund".equals(b.getText()))
                .findFirst().orElseThrow();
        var table = find(screen, JTable.class).getFirst();
        check(!review.isEnabled() && table.getRowCount() == 0, "Empty history");
        var guest = Customer.guest("Guest");
        var order = shop.draft(guest);
        var coffee = (MenuItem) shop.menu().getAvailableProducts().getFirst();
        shop.addLine(order, coffee.getProductId(), 1, "", coffee.getAvailableVariants().getFirst(), List.of());
        shop.pay(order, new CashPayment(BigDecimal.valueOf(50)));
        controller.refreshCurrentScreen();
        check(!review.isEnabled() && !table.isCellEditable(0, 4), "Undelivered order accepted");
        var cookie = shop.draft(guest);
        shop.addLine(cookie, "2", 1, "", null, List.of());
        var receipt = shop.pay(cookie, new CashPayment(BigDecimal.valueOf(25)));
        screen.openReceipt(receipt.getReceiptNumber());
        check(review.isEnabled() && table.isCellEditable(0, 4) && !table.isCellEditable(0, 1), "Wrong cell access");
        table.setValueAt("1.5", 0, 4);
        review.doClick(0);
        check(find(screen, JLabel.class).stream().anyMatch(l -> l.getText() != null
                && l.getText().contains("whole numbers")), "Fraction accepted");
        var query = find(screen, JTextField.class).getFirst();
        query.setText("999");
        query.postActionEvent();
        check(!review.isEnabled() && table.getRowCount() == 0, "Stale sale");
        var field = find(screen, JComboBox.class).getFirst();
        field.setSelectedItem("Sale #");
        query.setText(Integer.toString(receipt.getSaleId()));
        query.postActionEvent();
        check(review.isEnabled(), "Sale lookup");
        var quote = shop.quoteRefund(receipt.getReceiptNumber(),
                Map.of(receipt.getItems().getFirst().getSaleLineId(), 1), "All returned");
        shop.postRefund(quote, true);
        field.setSelectedItem("Order #");
        query.setText(Integer.toString(receipt.getOrderNumber()));
        query.postActionEvent();
        check(!review.isEnabled() && !table.isCellEditable(0, 4), "Fully refunded sale editable");
        check(find(screen, JTextArea.class).getFirst().getText().contains("All returned"), "Missing history");
        allowed.set(false);
        query.postActionEvent();
        check(controller.currentScreen() == ScreenController.Screen.HOME && table.getRowCount() == 0,
                "Revoked access retained details");
        controller.close();
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) matches.add(type.cast(child));
            if (child instanceof Container nested) matches.addAll(find(nested, type));
        }
        return matches;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
