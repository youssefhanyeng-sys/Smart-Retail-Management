package ui.console;

import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import ui.gui.MainFrame;
import util.IdGenerator;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Desktop test. Run with a display so the actual modal event loops are exercised. */
public final class POSScreenTest {
    private static MainFrame frame;
    private static final AtomicReference<Throwable> failure = new AtomicReference<>();

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) throw new IllegalStateException("Requires a desktop");
        var ids = new IdGenerator();
        var customers = new CustomerManager(ids);
        var member = customers.registerCustomer("Sample Customer", "01000000000", "sample@example.com");
        var loyalty = new LoyaltyService(customers, ids);
        var account = loyalty.enrollCustomer(member.getCustomerId());
        var shop = new DemoShop(ids, loyalty);
        SwingUtilities.invokeAndWait(() -> {
            frame = MainFrame.training(shop, customers, loyalty);
            try {
                frame.setLocation(-10000, -10000);
                frame.setAutoRequestFocus(false);
                frame.setVisible(true);
                check(!button(frame, "Checkout").isEnabled(), "Empty checkout");
                JTextField search = find(frame, JTextField.class).getFirst();
                search.setText("CK");
                check(find(frame, JButton.class).stream().noneMatch(b -> b.getText().startsWith("Coffee")),
                        "SKU filter");
                search.setText("");
                find(frame, JComboBox.class).getLast().setSelectedIndex(1);
                dialog("Coffee", d -> click(d, "Cancel"));
                check(rows() == 0, "Cancelled customization");
                dialog("Coffee", d -> {
                    find(d, JComboBox.class).getFirst().setSelectedIndex(1);
                    find(d, JSpinner.class).getFirst().setValue(1);
                    click(d, "Add to basket");
                });
                click(frame, "+");
                click(frame, "−");
                click(frame, "+");
                dialog("Cookie", d -> click(d, "Add to basket"));
                check(rows() == 2, "Line addition");
                click(frame, "Simulate 10%");
                label(frame, "157.50 EGP");
                click(frame, "Orders");
                label(frame, "DRAFT");
                check(!button(frame, "View receipt").isEnabled(), "Unpaid receipt");
                click(frame, "Resume draft");
                label(frame, "157.50 EGP");
                click(frame, "Home");
                click(frame, "Training POS");
                check(rows() == 2, "Lost draft");
                dialog("Checkout", d -> click(d, "Back to basket"));
                check(shop.history().isEmpty(), "Cancelled checkout posted");
                dialog("Checkout", d -> {
                    JTextField cash = find(d, JTextField.class).getFirst();
                    cash.setText("1.234");
                    click(d, "Confirm payment");
                    label(d, "two decimal");
                    cash.setText("1");
                    click(d, "Confirm payment");
                    label(d, "declined");
                    check(shop.history().isEmpty() && account.getPointsBalance() == 0, "Decline posted");
                    cash.setText("200");
                    label(d, "42.50 EGP");
                    JButton pay = button(d, "Confirm payment");
                    pay.doClick(0);
                    pay.doClick(0);
                });
                String receipt = find(frame, JTextArea.class).getFirst().getText();
                check(receipt.contains("Customer: Sample Customer") && receipt.contains("Extra shot")
                        && receipt.contains("Change: 42.50"), "Receipt " + receipt);
                click(frame, "Back to POS");
                check(rows() == 0 && shop.history().size() == 1, "Duplicate sale");
                check(account.getPointsBalance() == 15 && shop.pending().size() == 1, "Points or ticket");
                check(shop.inventory().stream().anyMatch(s -> s.contains("960 g")), "Ingredient deduction");
                click(frame, "Last receipt");
                check(find(frame, JTextArea.class).getFirst().getText().equals(receipt), "Receipt changed");
                click(frame, "Back to POS");
                check(shop.history().size() == 1, "Reprint posted a sale");
                dialog("Cookie", d -> {
                    find(d, JSpinner.class).getFirst().setValue(20);
                    click(d, "Add to basket");
                });
                click(frame, "Checkout");
                label(frame, "Insufficient stock");
                check(rows() == 1, "Stock error lost basket");
                click(frame, "Receipts");
                click(frame, "Back to POS");
                check(rows() == 1, "Receipt history lost draft");
                click(frame, "Remove");
                for (int method : List.of(1, 2)) {
                    dialog("Cookie", d -> click(d, "Add to basket"));
                    dialog("Checkout", d -> {
                        find(d, JComboBox.class).getFirst().setSelectedIndex(method);
                        var approve = find(d, JCheckBox.class).getFirst();
                        approve.setSelected(false);
                        click(d, "Confirm payment");
                        label(d, "declined");
                        approve.setSelected(true);
                        click(d, "Confirm payment");
                    });
                    check(find(frame, JTextArea.class).getFirst().getText()
                            .equals(shop.receipts().getFirst().formatReceipt()), "Wrong electronic receipt");
                    click(frame, "Back to POS");
                    check(shop.history().size() == method + 1, "Electronic payment");
                    check(shop.history().getLast().sale().getCustomerId() == 0, "Leaked member");
                }
                check(shop.history().getFirst().sale().getTotal().compareTo(new BigDecimal("157.50")) == 0,
                        "Total");
                check(account.getPointsBalance() == 15 && shop.pending().size() == 1, "Guest retail side effects");
                click(frame, "Receipts");
                find(frame, JTextField.class).getFirst().setText("1");
                click(frame, "Search");
                check(find(frame, JTextArea.class).getFirst().getText().equals(receipt), "Historic receipt changed");
                click(frame, "Show all");
                check(find(frame, JList.class).getFirst().getModel().getSize() == 3, "Receipt count");
                click(frame, "Orders");
                label(frame, "PAID");
                check(!button(frame, "Return items").isEnabled(), "Undelivered refund enabled");
                check(!button(frame, "Cancel draft").isEnabled(), "Paid order cancellation");
                click(frame, "View receipt");
                check(find(frame, JTextArea.class).getFirst().getText().equals(receipt), "Wrong linked receipt");
                click(frame, "Orders");
                click(frame, "Open kitchen");
                label(frame, "Waiting   1");
                String instructions = find(frame, JTextArea.class).getFirst().getText();
                check(instructions.contains("Sample Customer") && instructions.contains("2 × Coffee")
                        && instructions.contains("Large") && instructions.contains("Extra shot")
                        && instructions.contains("Cookie"), "Mixed ticket " + instructions);
                check(!instructions.contains("EGP") && !instructions.contains(member.getPhone()),
                        "Private details on kitchen screen");
                click(frame, "Start preparation");
                click(frame, "Orders");
                label(frame, "PREPARING");
                click(frame, "Open kitchen");
                click(frame, "Mark ready");
                click(frame, "Orders");
                label(frame, "READY");
                click(frame, "Open kitchen");
                click(frame, "Mark delivered");
                check(shop.pending().isEmpty() && shop.history().getFirst().order().getStatus()
                        == order.OrderStatus.COMPLETED, "POS delivery");
                click(frame, "Orders");
                label(frame, "COMPLETED");
                check(!button(frame, "Open kitchen").isEnabled(), "Completed order kitchen access");
                click(frame, "Return items");
                label(frame, "Paid 157.50 EGP");
                check(rows() == 2, "Wrong return receipt");
                var returnItems = find(frame, JTable.class).getFirst();
                returnItems.setValueAt("1", 0, 4);
                returnItems.setValueAt("1", 1, 4);
                find(frame, JTextField.class).getLast().setText("Training return");
                dialog("Review refund", d -> {
                    String quote = find(d, JTextArea.class).getFirst().getText();
                    check(quote.contains("90.00 EGP") && quote.contains("Points to reverse: 9"), "Wrong preview");
                    click(d, "Cancel");
                });
                check(account.getPointsBalance() == 15 && shop.returnSale(1).history().isEmpty(), "Cancelled refund");
                click(frame, "Orders");
                click(frame, "New order");
                check(rows() == 0 && shop.history().size() == 3, "Kitchen changed sales");
                dialog("Cookie", d -> click(d, "Add to basket"));
                click(frame, "Find customer");
                label(frame, "Points: 15");
                check(rows() == 1, "Guest sales leaked into member history");
                dialog("New customer", d -> click(d, "Cancel"));
                check(customers.listCustomers().size() == 1, "Cancelled registration");
                dialog("New customer", d -> {
                    var fields = find(d, JTextField.class);
                    fields.get(0).setText("Alex");
                    fields.get(1).setText("01");
                    fields.get(2).setText("alex@example.com");
                    click(d, "Register");
                    label(d, "Invalid phone");
                    fields.get(1).setText(member.getPhone());
                    click(d, "Register");
                    label(d, "already belongs");
                    fields.get(1).setText("01123456789");
                    fields.get(2).setText("SAMPLE@example.com");
                    click(d, "Register");
                    label(d, "already belongs");
                    fields.get(2).setText("alex@example.com");
                    click(d, "Register");
                });
                var alex = customers.findByPhone("01123456789");
                check(alex.getCustomerId() == 2 && rows() == 0, "New profile");
                label(frame, "Not enrolled");
                click(frame, "Enroll in loyalty");
                label(frame, "Points: 0");
                check(!button(frame, "Enroll in loyalty").isEnabled(), "Repeat enrollment");
                click(frame, "Use for order");
                check(rows() == 1, "Customer selection lost basket");
                click(frame, "Simulate 10%");
                click(frame, "Customers");
                dialog("Edit profile", d -> {
                    var fields = find(d, JTextField.class);
                    fields.get(0).setText("Alex Green");
                    fields.get(2).setText("bad email");
                    click(d, "Save changes");
                    label(d, "Invalid email");
                    check(alex.getFullName().equals("Alex"), "Partial edit");
                    fields.get(2).setText("alex@example.com");
                    click(d, "Save changes");
                });
                click(frame, "Use for order");
                label(frame, "25.00 EGP");
                dialog("Checkout", d -> {
                    find(d, JTextField.class).getFirst().setText("30");
                    click(d, "Confirm payment");
                });
                check(shop.history().getLast().sale().getCustomerId() == alex.getCustomerId(),
                        "Wrong member charged");
                check(find(frame, JTextArea.class).getFirst().getText().contains("Customer: Alex Green"),
                        "Edited name missing from receipt");
                click(frame, "Customers");
                label(frame, "Points: 2");
                check(rows() == 1, "Missing customer order");
                var searchBox = find(frame, JTextField.class).getFirst();
                searchBox.setText("nobody");
                click(frame, "Search");
                check(rows() == 0 && !button(frame, "Use for order").isEnabled(), "Stale customer data");
                searchBox.setText("sAMPle");
                click(frame, "Search");
                label(frame, "Points: 15");
                searchBox.setText("456789");
                click(frame, "Search");
                label(frame, "Points: 2");
                dialog("New customer", d -> {
                    var fields = find(d, JTextField.class);
                    fields.get(0).setText("Taylor");
                    fields.get(1).setText("01234567890");
                    fields.get(2).setText("taylor@example.com");
                    find(d, JCheckBox.class).getFirst().setSelected(true);
                    click(d, "Register");
                });
                check(loyalty.findAccount(customers.findByPhone("01234567890").getCustomerId()) != null,
                        "Enroll at registration");
                click(frame, "Use for order");
                dialog("Cookie", d -> click(d, "Add to basket"));
                click(frame, "Customers");
                click(frame, "Use guest");
                check(find(frame, JComboBox.class).getLast().getSelectedIndex() == 0, "Guest selection");
                check(rows() == 1, "Guest switch lost draft");
                click(frame, "Returns");
                var refundTable = find(frame, JTable.class).getFirst();
                check(refundTable.editCellAt(0, 4), "Quantity cell did not open");
                ((JTextField) refundTable.getEditorComponent()).setText("1");
                refundTable.setValueAt("1", 1, 4);
                click(frame, "Review refund");
                label(frame, "Return reason required");
                find(frame, JTextField.class).getLast().setText("Wrong order");
                dialog("Review refund", d -> click(d, "Simulate manager approval"));
                label(frame, "Refunded 90.00 EGP");
                check(account.getPointsBalance() == 6 && shop.returnSale(1).history().size() == 1,
                        "Multi-line refund did not post once");
                check(!refundTable.isCellEditable(1, 4), "Fully returned line editable");
                click(frame, "Review refund");
                check(shop.returnSale(1).history().size() == 1, "Repeated refund posted");
                click(frame, "Receipts");
                find(frame, JTextField.class).getFirst().setText("1");
                click(frame, "Search");
                check(find(frame, JTextArea.class).getFirst().getText().equals(receipt), "Refund changed receipt");
                click(frame, "Reports");
                label(frame, "Orders: 4");
                label(frame, "Net collected: 142.50");
                label(frame, "Returns: 1");
                label(frame, "90.00");
                click(frame, "Training POS");
                check(rows() == 1, "Return lost draft");
                String sales = shop.report();
                var inventory = shop.inventory();
                click(frame, "Orders");
                find(frame, JComboBox.class).getFirst().setSelectedItem("DRAFT");
                dialog("Cancel draft", d -> click(d, "No"));
                click(frame, "Resume draft");
                check(rows() == 1, "Declining cancellation cleared basket");
                click(frame, "Orders");
                dialog("Cancel draft", d -> click(d, "Yes"));
                find(frame, JComboBox.class).getFirst().setSelectedItem("CANCELLED");
                label(frame, "CANCELLED");
                check(!button(frame, "View receipt").isEnabled() && !button(frame, "Cancel draft").isEnabled(),
                        "Cancelled order still actionable");
                check(shop.report().equals(sales) && shop.inventory().equals(inventory), "Cancellation posted a sale");
                click(frame, "New order");
                check(rows() == 0, "Cancelled draft still in POS");
            } finally {
                frame.dispose();
            }
        });
        System.out.println("Swing POS checks passed");
    }

    private static int rows() { return find(frame, JTable.class).getFirst().getRowCount(); }

    private static void label(Container root, String text) {
        check(find(root, JLabel.class).stream().anyMatch(l -> l.getText() != null && l.getText().contains(text)),
                "Missing label " + text);
    }

    private static void afterOpen(Consumer<JDialog> task) {
        SwingUtilities.invokeLater(() -> {
            try {
                for (Window window : Window.getWindows()) {
                    if (window instanceof JDialog dialog && dialog.isShowing()) {
                        dialog.setLocation(-10000, -10000);
                        task.accept(dialog);
                        return;
                    }
                }
                throw new AssertionError("Missing dialog");
            } catch (Throwable problem) {
                failure.set(problem);
                frame.dispose();
            }
        });
    }

    private static void dialog(String action, Consumer<JDialog> task) {
        afterOpen(task);
        click(frame, action);
        if (failure.get() != null) throw new AssertionError(action, failure.get());
    }

    private static JButton button(Container root, String text) {
        return find(root, JButton.class).stream().filter(b -> b.getText() != null && b.getText().startsWith(text))
                .findFirst().orElseThrow(() -> new AssertionError("Missing button " + text));
    }

    private static void click(Container root, String text) {
        JButton button = button(root, text);
        check(button.isEnabled(), "Disabled " + text);
        button.doClick(0);
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> result = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (!child.isShowing()) continue;
            if (type.isInstance(child)) result.add(type.cast(child));
            if (child instanceof Container nested) result.addAll(find(nested, type));
        }
        return result;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
