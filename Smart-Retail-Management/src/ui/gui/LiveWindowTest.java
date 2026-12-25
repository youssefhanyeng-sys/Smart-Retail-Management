package ui.gui;

import order.OrderStatus;
import payment.CashPayment;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import receipt.Receipt;
import store.Cart;
import store.LiveStoreTest;
import transaction.returns.Return;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** The store window with real staff: sign in by role, sell, prepare, hand over and refund. */
public final class LiveWindowTest {
    private static final String SECRET = "window-test-secret";
    private static MainFrame frame;

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Run LiveWindowTest with a display to check the staff window");
            return;
        }
        Path root = Files.createTempDirectory("smart-coffee-staff-window");
        try {
            Path folder = root.resolve("shop");
            StateCoordinator state = new StateCoordinator(new FileDataStore(folder));
            new StoreSetup(state, true).save(StoreSetup.parse("EGP", "7:00", "24:00", "14", "10", "2", "", false));
            LiveStoreTest.seed(state, SECRET);
            StoreSetup setup = new StoreSetup(state, false);
            AtomicReference<Receipt> printed = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(setup, setup.currentSettings(), prompt -> true);
                frame.setAutoRequestFocus(false);
                frame.setLocation(-10000, -10000);
                frame.setVisible(true);
                check(visible("HOME") && homeText().contains("24:00"), "Home with midnight closing");
                frame.showScreen("pos");
                check(visible("HOME"), "Till open without sign-in");
                check(!button("Sign out").isVisible(), "Sign out before sign-in");
            });
            signIn("cashier", "POS");
            SwingUtilities.invokeAndWait(() -> {
                check(button("Sign out").isVisible(), "Sign out hidden");
                frame.showScreen("kitchen");
                check(visible("POS"), "Cashier reached the kitchen board");
                POSScreen till = find(frame, POSScreen.class).getFirst();
                till.receiptViewer = printed::set;
                till.openShift(SECRET.toCharArray(), new BigDecimal("100"));
                till.addLine(new Cart.Line("10", "L", Map.of("shot", 1), 1, "No sugar"));
                till.addLine(new Cart.Line("11", null, Map.of(), 1, ""));
                check(labels(card("POS")).stream().anyMatch(t -> t.contains("Total") && t.contains("114.00")),
                        "Basket total with tax");
                try {
                    till.addLine(new Cart.Line("11", null, Map.of(), 40, ""));
                    throw new AssertionError("Over-stock line accepted");
                } catch (IllegalStateException expected) {
                    check(table(card("POS")).getRowCount() == 2, "Rejected line kept in basket");
                }
                Receipt receipt = till.checkout(new CashPayment(new BigDecimal("120")));
                check(receipt.getTotal().compareTo(new BigDecimal("114.00")) == 0, "Checkout total");
                check(!till.hasDraft(), "Basket cleared after payment");
            });
            await(() -> printed.get() != null, "Receipt not shown");
            signOut();
            signIn("barista", "KITCHEN");
            SwingUtilities.invokeAndWait(() -> {
                check(find(card("KITCHEN"), JTextArea.class).stream().anyMatch(t -> t.getText().contains("No sugar")),
                        "Ticket on the kitchen board");
                click(card("KITCHEN"), "Start preparation");
                click(card("KITCHEN"), "Mark ready");
                frame.showScreen("pos");
                check(visible("KITCHEN"), "Barista reached the till");
            });
            signOut();
            signIn("cashier", "POS");
            SwingUtilities.invokeAndWait(() -> {
                POSScreen till = find(frame, POSScreen.class).getFirst();
                check(till.readyOrders().size() == 1, "Ready order listed at the till");
                find(card("POS"), JList.class).getFirst().setSelectedIndex(0);
                click(card("POS"), "Mark handed over");
                check(till.readyOrders().isEmpty(), "Order handed over");
                frame.showScreen("returns");
                check(visible("RETURNS"), "Cashier refund screen");
                ReturnManagementScreen refunds = find(frame, ReturnManagementScreen.class).getFirst();
                refunds.approver = quote -> new ReturnManagementScreen.Approval("manager", SECRET.toCharArray(), false);
                refunds.openReceipt(printed.get().getReceiptNumber());
                refunds.setRefundQuantity(1, 1);
                refunds.setReason("Stale");
                refunds.reviewRefund();
            });
            var saved = new FileDataStore(folder).load();
            check(saved.getOrders().getFirst().getStatus() == OrderStatus.COMPLETED, "Hand-over saved");
            check(saved.getTransactions().stream().anyMatch(t -> t instanceof Return r
                    && r.getTotal().compareTo(new BigDecimal("28.50")) == 0), "Refund saved");
            SwingUtilities.invokeAndWait(() -> {
                button("Sign out").doClick();
                check(visible("HOME"), "Signed out");
                frame.showScreen("returns");
                check(visible("HOME"), "Refunds open after sign-out");
                frame.dispose();
            });
            System.out.println("Staff window checks passed");
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame != null) frame.dispose(); });
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void signIn(String user, String landing) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.showScreen("login");
            check(visible("LOGIN") && !button("Create the owner account").isVisible(), "Login screen");
            JPanel login = card("LOGIN");
            find(login, JTextField.class).stream().filter(f -> !(f instanceof JPasswordField)).findFirst()
                    .orElseThrow().setText(user);
            find(login, JPasswordField.class).getFirst().setText(SECRET);
            click(login, "Sign in");
        });
        await(() -> visible(landing), user + " did not land on " + landing);
    }

    private static void signOut() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            button("Sign out").doClick();
            check(visible("HOME"), "Sign out did not return home");
        });
    }

    private static String homeText() {
        return String.join(" ", labels(card("HOME")));
    }

    private static List<String> labels(Container root) {
        return find(root, JLabel.class).stream().map(JLabel::getText).toList();
    }

    private static JTable table(Container root) {
        return find(root, JTable.class).getFirst();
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
        find(root, JButton.class).stream().filter(b -> text.equals(b.getText()) && b.isShowing())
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
