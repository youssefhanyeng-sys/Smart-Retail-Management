package ui.gui;

import persistence.FileDataStore;
import persistence.StateCoordinator;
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

/** Phase 4 screens on the sample shop: Today, Suppliers and Staff shifts. */
public final class OfficeWindowTest {
    private static MainFrame frame;
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Run OfficeWindowTest with a display to check the office screens");
            return;
        }
        Path root = Files.createTempDirectory("smart-coffee-office");
        try {
            StateCoordinator state = new StateCoordinator(new FileDataStore(root.resolve("shop")));
            Clock clock = Clock.systemDefaultZone();
            SampleData.seed(state, clock);
            SampleData.seedHistory(state, clock);
            LiveStore store = new LiveStore(state, clock);
            char[] pw = SampleData.PASSWORD.toCharArray();
            var cashier = store.login("cashier", pw.clone());
            store.accounts().openShift(cashier, pw.clone(), new BigDecimal("200"));
            store.accounts().closeShift(cashier, pw.clone(), new BigDecimal("195"));
            StoreSetup setup = new StoreSetup(state, false);
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(setup, setup.currentSettings(), prompt -> true);
                frame.setAutoRequestFocus(false);
                frame.setLocation(-10000, -10000);
                frame.setVisible(true);
            });
            signIn("manager");
            SwingUtilities.invokeAndWait(() -> {
                check(card("TODAY").isVisible(), "Manager lands on Today");
                OwnerDashboard today = find(frame, OwnerDashboard.class).getFirst();
                check(today.salesText().startsWith("0.00"), "No sales yet today: " + today.salesText());
                check(today.shiftText().equals("Not open"), "Manager has no shift");
                check(!today.alerts.isEmpty(), "Stock alerts shown");
                find(frame, JButton.class).stream().filter(b -> "today-reports".equals(b.getName())).findFirst()
                        .orElseThrow().doClick();
                check(card("REPORTS").isVisible(), "Tile link opens Reports");

                frame.showScreen("suppliers");
                check(card("SUPPLIERS").isVisible(), "Manager opens Suppliers");
                SupplierManagementScreen suppliers = find(frame, SupplierManagementScreen.class).getFirst();
                suppliers.confirm = question -> true;
                suppliers.selectByName("Delta Coffee Supplies");
                check(suppliers.deliveries.getRowCount() == 2, "Two deliveries: " + suppliers.deliveries.getRowCount());
                suppliers.phone.setText("0223335555");
                suppliers.saveChanges();
                check(suppliers.status.getText().contains("saved"), "Saved: " + suppliers.status.getText());
                suppliers.clearForm();
                suppliers.company.setText("Nile Dairy");
                suppliers.phone.setText("0100 222 3333");
                suppliers.addSupplier();
                check(suppliers.status.getText().contains("Nile Dairy added"), "Added: " + suppliers.status.getText());
                check(suppliers.deliveries.getRowCount() == 0, "New supplier has no deliveries");
                suppliers.addSupplier();
                check(!suppliers.status.getText().contains("added"), "Duplicate name refused");
                suppliers.selectByName("Nile Dairy");
                suppliers.deactivate();
                check(suppliers.status.getText().contains("deactivated"), "Deactivated");
                check(!suppliers.saveChanges.isEnabled(), "Inactive supplier is read-only");

                frame.showScreen("shifts");
                check(card("SHIFTS").isVisible(), "Manager opens Staff shifts");
                ShiftManagementScreen shifts = find(frame, ShiftManagementScreen.class).getFirst();
                check(shifts.rows.getRowCount() == 1 && "-5.00".equals(shifts.rows.getValueAt(0, 6)),
                        "Closed shift 5 short");
                check(shifts.summary.getText().contains("1 short"), "Summary: " + shifts.summary.getText());
                click(frame, "Sign out");
            });
            var saved = new FileDataStore(root.resolve("shop")).load();
            check(saved.getSuppliers().stream().anyMatch(s -> s.getPhone().equals("0223335555")), "Edit saved");
            check(saved.getSuppliers().stream().anyMatch(s -> s.getCompanyName().equals("Nile Dairy") && !s.isActive()),
                    "Deactivation saved");
            signIn("owner");
            SwingUtilities.invokeAndWait(() -> {
                frame.showScreen("settings");
                SettingsScreen settings = find(frame, SettingsScreen.class).getFirst();
                check(settings.pointValue.getText().equals("0.50"), "Point value shown: " + settings.pointValue.getText());
                settings.pointValue.setText("0.75");
                settings.savePointValue();
                check(settings.status.getText().startsWith("Point value saved"), "Saved: " + settings.status.getText());
                settings.pointValue.setText("-1");
                settings.savePointValue();
                check(!settings.status.getText().startsWith("Point value saved"), "Negative value refused");
                click(frame, "Sign out");
            });
            var owner = store.login("owner", pw.clone());
            check(store.catalog(owner).getPointValue().compareTo(new BigDecimal("0.75")) == 0, "Till uses the new value");
            signIn("cashier");
            SwingUtilities.invokeAndWait(() -> {
                check(card("POS").isVisible(), "Cashier still lands on the till");
                frame.showScreen("suppliers");
                frame.showScreen("shifts");
                frame.showScreen("today");
                check(card("POS").isVisible(), "Cashier kept out of office screens");
                frame.dispose();
            });
            System.out.println("Office window checks passed (" + checks + ")");
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame != null) frame.dispose(); });
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void signIn(String user) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            frame.showScreen("login");
            JPanel login = card("LOGIN");
            find(login, JTextField.class).stream().filter(f -> !(f instanceof JPasswordField)).findFirst()
                    .orElseThrow().setText(user);
            find(login, JPasswordField.class).getFirst().setText(SampleData.PASSWORD);
            click(login, "Sign in");
        });
        boolean[] in = new boolean[1];
        for (int i = 0; i < 200 && !in[0]; i++) {
            Thread.sleep(25);
            SwingUtilities.invokeAndWait(() -> in[0] = !card("LOGIN").isVisible());
        }
        check(in[0], user + " signed in");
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

    private static void click(Container root, String text) {
        find(root, JButton.class).stream().filter(b -> text.equals(b.getText()) && b.isShowing())
                .findFirst().orElseThrow(() -> new AssertionError("No button " + text)).doClick();
    }

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }
}
