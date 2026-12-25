package ui.gui;

import expense_transaction_queries.Expense;
import order.OrderStatus;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import store.SampleData;
import store.Accounts;
import transaction.sale.Sale;
import ui.StoreSetup;

import javax.swing.*;
import java.awt.*;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** The sample shop's history, then the Reports screen: totals, chart, statement and expenses. */
public final class ReportsWindowTest {
    private static MainFrame frame;
    private static int checks;

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Run ReportsWindowTest with a display to check the reports screen");
            return;
        }
        Path root = Files.createTempDirectory("smart-coffee-reports");
        try {
            StateCoordinator state = new StateCoordinator(new FileDataStore(root.resolve("shop")));
            Clock clock = Clock.systemDefaultZone();
            SampleData.seed(state, clock);
            SampleData.seedHistory(state, clock);
            LocalDate today = LocalDate.now(clock);
            var data = state.getCurrentState();
            Set<LocalDate> days = data.getTransactions().stream().filter(Sale.class::isInstance)
                    .map(t -> ((Sale) t).getTimestamp().toLocalDate()).collect(Collectors.toSet());
            check(days.size() == 13 && !days.contains(today) && days.contains(today.minusDays(13)),
                    "Sales on each of the last 13 days: " + days.size());
            check(data.getKitchenTickets().stream().allMatch(t -> t.getStatus() == OrderStatus.COMPLETED),
                    "History leaves the kitchen board empty");
            check(data.getLoyaltyAccounts().getFirst().getPointsBalance() > 0, "Laila has points to spend");
            check(state.getCurrentState().validateReferences(), "History is consistent");

            StoreSetup setup = new StoreSetup(state, false);
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(setup, setup.currentSettings(), prompt -> true);
                frame.setAutoRequestFocus(false);
                frame.setLocation(-10000, -10000);
                frame.setVisible(true);
            });
            signIn("cashier");
            SwingUtilities.invokeAndWait(() -> {
                frame.showScreen("reports");
                check(!card("REPORTS").isVisible(), "Cashier kept out of reports");
                check(find(frame, JButton.class).stream().noneMatch(b -> "Reports".equals(b.getText()) && b.isShowing()),
                        "No Reports link for a cashier");
                click(frame, "Sign out");
            });
            signIn("manager");
            SwingUtilities.invokeAndWait(() -> {
                frame.showScreen("reports");
                check(card("REPORTS").isVisible(), "Manager opens reports");
                ReportsScreen reports = find(frame, ReportsScreen.class).getFirst();
                reports.choosePeriod(1);
                reports.runReport();
                var report = reports.currentReport();
                check(report != null && report.getSalesCount() > 0, "Last 7 days has sales");
                check(reports.chart.days().size() == 7, "Seven bars");
                BigDecimal bars = reports.chart.days().stream().map(Accounts.DaySales::getNetSales)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
                check(bars.compareTo(report.netSales()) == 0, "Bars add up to net sales " + bars + " vs " + report.netSales());
                check(reports.statement.getText().contains("Profit and loss"), "Statement shown");
                check(reports.sellers.getRowCount() > 0, "Best sellers listed");

                reports.choosePeriod(3);
                reports.runReport();
                int before = reports.expenses.getRowCount();
                BigDecimal costs = reports.currentReport().getExpenseTotal();
                reports.category.setSelectedItem(Expense.Category.OTHER);
                reports.description.setText("Coffee filters");
                reports.amount.setText("150");
                reports.date.setText(today.toString());
                reports.reference.setText("Cash");
                reports.recordExpense();
                check(reports.status.getText().equals("Expense recorded."), "Saved: " + reports.status.getText());
                check(reports.expenses.getRowCount() == before + 1, "Expense listed");
                check(reports.currentReport().getExpenseTotal().subtract(costs).compareTo(new BigDecimal("150")) == 0,
                        "Report includes the expense");
                reports.amount.setText("abc");
                reports.description.setText("Bad");
                reports.recordExpense();
                check(reports.status.getText().contains("amount"), "Bad amount refused: " + reports.status.getText());

                reports.from.setText("19-12-2026");
                reports.runReport();
                check(reports.status.getText().contains("2026-12-19"), "Bad date explained");
                reports.from.setText(today.toString());
                reports.to.setText(today.minusDays(1).toString());
                reports.runReport();
                check(reports.status.getText().toLowerCase().contains("start"), "Backwards range refused: " + reports.status.getText());
                frame.dispose();
            });
            System.out.println("Reports window checks passed (" + checks + ")");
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
