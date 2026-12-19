package ui.gui;

import payment.CashPayment;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import product.Product;
import receipt.Receipt;
import store.Cart;
import store.LiveStore;
import store.SampleData;
import ui.StoreSetup;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The till on the sample shop: a shift must be open to sell, then a dine-in sale for a
 * loyalty member with a manager-approved discount, then a sale paid partly with points.
 */
public final class TillWindowTest {
    private static MainFrame frame;
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Run TillWindowTest with a display to check the till");
            return;
        }
        Path root = Files.createTempDirectory("smart-coffee-till");
        try {
            StateCoordinator state = new StateCoordinator(new FileDataStore(root.resolve("shop")));
            SampleData.seed(state, Clock.systemDefaultZone());
            LiveStore store = new LiveStore(state);
            StoreSetup setup = new StoreSetup(state, false);
            char[] pw = SampleData.PASSWORD.toCharArray();
            String latte = productId(state, "Latte");
            String croissant = productId(state, "Butter croissant");
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(setup, setup.currentSettings(), prompt -> true);
                frame.setAutoRequestFocus(false);
                frame.setLocation(-10000, -10000);
                frame.setVisible(true);
                frame.showScreen("login");
                JPanel login = card("LOGIN");
                find(login, JTextField.class).stream().filter(f -> !(f instanceof JPasswordField)).findFirst()
                        .orElseThrow().setText("cashier");
                find(login, JPasswordField.class).getFirst().setText(SampleData.PASSWORD);
                click(login, "Sign in");
            });
            for (int i = 0; i < 200 && !visible("POS"); i++) Thread.sleep(25);
            check(visible("POS"), "Cashier lands on the till");

            SwingUtilities.invokeAndWait(() -> {
                LivePOSScreen till = find(frame, LivePOSScreen.class).getFirst();
                till.receiptViewer = receipt -> { };
                var session = store.login("cashier", SampleData.PASSWORD.toCharArray());

                // No shift, no sale.
                check(till.shiftText().contains("not open"), "Banner asks to open the shift");
                check(button("Open shift").isShowing(), "Open shift button");
                till.addLine(new Cart.Line(croissant, null, Map.of(), 1, ""));
                rejects(() -> till.checkout(new CashPayment(new BigDecimal("100"))), "Open your shift", "Sale without a shift");
                check(till.hasDraft(), "Basket kept after refusal");
                rejects(() -> till.openShift("wrong-password".toCharArray(), new BigDecimal("300")), "",
                        "Shift with the wrong password");
                till.openShift(pw.clone(), new BigDecimal("300"));
                check(till.shiftText().startsWith("Shift open") && till.shiftText().contains("300.00"),
                        "Banner shows the open shift: " + till.shiftText());
                check(!button("Open shift").isShowing(), "Open shift button hidden");

                // Dine-in for Laila with the manager's 20 off.
                till.addLine(new Cart.Line(latte, "V1", Map.of(), 1, ""));
                rejects(() -> till.chooseDineIn(0), "table", "Dine in without a table");
                till.chooseDineIn(4);
                LiveStore.CustomerView laila = store.findCustomers(session, "Laila").getFirst();
                till.chooseCustomer(laila);
                check(!till.pointsShown(), "No points row with an empty balance");
                int managerOff = store.catalog(session).discounts().stream()
                        .filter(LiveStore.DiscountView::needsApproval).findFirst().orElseThrow().policyId();
                till.chooseDiscount(managerOff);
                check(!till.totalsText().contains("Discount"), "Unapproved discount not priced yet");
                check(labels(card("POS")).stream().anyMatch(t -> t.contains("manager approves")), "Approval note");
                rejects(() -> till.checkout(new CashPayment(new BigDecimal("200"))), "approve", "Unapproved discount");
                rejects(() -> till.checkout(new CashPayment(new BigDecimal("200")), "cashier", pw.clone()), "",
                        "Cashier approves own discount");
                Receipt first = till.checkout(new CashPayment(new BigDecimal("200")), "manager", pw.clone());
                check(first.getTotal().compareTo(new BigDecimal("96.90")) == 0, "Approved discount total " + first.getTotal());
                check(!till.hasDraft(), "Basket cleared");
            });
            var saved = state.getCurrentState();
            check(saved.getOrders().getFirst().getTableSessionId() == 4, "Table saved");
            check(saved.getOrders().getFirst().getCustomerId() > 0, "Customer saved on the order");
            int earned = saved.getLoyaltyAccounts().getFirst().getPointsBalance();
            check(earned > 0, "Points earned");

            SwingUtilities.invokeAndWait(() -> {
                LivePOSScreen till = find(frame, LivePOSScreen.class).getFirst();
                var session = store.login("cashier", SampleData.PASSWORD.toCharArray());
                LiveStore.CustomerView laila = store.findCustomers(session, "Laila").getFirst();
                check(laila.points() == earned, "Search shows the new balance");
                till.addLine(new Cart.Line(croissant, null, Map.of(), 2, ""));
                till.chooseCustomer(laila);
                check(till.pointsShown(), "Points row for a member with points");
                rejects(() -> till.choosePoints(earned + 1), "", "More points than the balance");
                check(!till.totalsText().contains("Discount"), "Refused points undone");
                till.choosePoints(earned);
                BigDecimal off = new BigDecimal("0.50").multiply(BigDecimal.valueOf(earned));
                check(till.totalsText().contains("Discount -" + Money.money(off)), "Points priced: " + till.totalsText());
                Receipt second = till.checkout(new CashPayment(new BigDecimal("200")));
                BigDecimal expected = new BigDecimal("90").subtract(off).multiply(new BigDecimal("1.14"))
                        .setScale(2, java.math.RoundingMode.HALF_UP);
                check(second.getTotal().compareTo(expected) == 0, "Points total " + second.getTotal() + " vs " + expected);
            });
            check(state.getCurrentState().getLoyaltyMovements().stream()
                    .anyMatch(m -> m.getPointsChange() == -earned), "Points spent recorded");
            int after = state.getCurrentState().getLoyaltyAccounts().getFirst().getPointsBalance();
            int earnedAgain = state.getCurrentState().getLoyaltyMovements().getLast().getPointsChange();
            check(after == earnedAgain, "Balance is what the second sale earned (" + after + ")");

            // The checkout window asks for the manager when the discount needs one.
            SwingUtilities.invokeAndWait(() -> {
                LivePOSScreen till = find(frame, LivePOSScreen.class).getFirst();
                var order = state.getCurrentState().getOrders().getFirst();
                List<String> calls = new ArrayList<>();
                CheckoutDialog dialog = new CheckoutDialog(till, order, (method, user, secret) -> {
                    calls.add(user);
                    return null;
                }, "EGP", true, "Laila Regular");
                dialog.cash.setText("500");
                dialog.confirm((method, user, secret) -> { calls.add(user); return null; });
                check(calls.isEmpty() && dialog.message.getText().contains("manager"), "Approver required");
                dialog.approver.setText("manager");
                dialog.approverPassword.setText(SampleData.PASSWORD);
                dialog.confirm((method, user, secret) -> {
                    check(new String(secret).equals(SampleData.PASSWORD), "Password passed on");
                    calls.add(user);
                    return null;
                });
                check(calls.equals(List.of("manager")), "Approver passed on");
                check(dialog.approverPassword.getPassword().length == 0, "Password field cleared");
                dialog.dispose();
                frame.dispose();
            });
            System.out.println("Till window checks passed (" + checks + ")");
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame != null) frame.dispose(); });
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private interface Step { void run() throws Exception; }

    private static void rejects(Step step, String text, String message) {
        try {
            step.run();
        } catch (RuntimeException | AssertionError expected) {
            if (expected instanceof AssertionError) throw (AssertionError) expected;
            check(expected.getMessage() != null && expected.getMessage().toLowerCase().contains(text.toLowerCase()),
                    message + ": " + expected.getMessage());
            return;
        } catch (Exception other) {
            throw new AssertionError(message + ": " + other, other);
        }
        throw new AssertionError(message + " was accepted");
    }

    private static String productId(StateCoordinator state, String name) {
        return state.getCurrentState().getProducts().stream().filter(p -> p.getName().equals(name))
                .map(Product::getProductId).findFirst().orElseThrow();
    }

    private static List<String> labels(Container root) {
        return find(root, JLabel.class).stream().map(JLabel::getText).toList();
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

    private static boolean visible(String name) {
        boolean[] shown = new boolean[1];
        try {
            if (SwingUtilities.isEventDispatchThread()) return card(name).isVisible();
            SwingUtilities.invokeAndWait(() -> shown[0] = card(name).isVisible());
        } catch (Exception e) {
            throw new AssertionError(e);
        }
        return shown[0];
    }

    private static JButton button(String text) {
        return find(frame, JButton.class).stream().filter(b -> text.equals(b.getText())).findFirst().orElseThrow();
    }

    private static void click(Container root, String text) {
        find(root, JButton.class).stream().filter(b -> text.equals(b.getText()) && b.isShowing())
                .findFirst().orElseThrow(() -> new AssertionError("No button " + text)).doClick();
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
