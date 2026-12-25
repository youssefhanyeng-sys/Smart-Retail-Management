package ui.gui;

import expense_transaction_queries.Expense;
import expense_transaction_queries.FinancialReport;
import store.Accounts;

import java.awt.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

/**
 * Profit and loss for any dates, a sales-by-day chart, the best sellers and the shop's
 * running costs. Owners and managers only; every figure comes from {@link Accounts}.
 */
final class ReportsScreen extends BackOfficeScreen {
    private static final String[] PERIODS = {"Today", "Last 7 days", "Last 30 days", "This month", "Last month", "Custom"};
    private final Accounts accounts;
    private final SessionSource session;
    final JComboBox<String> period = new JComboBox<>(PERIODS);
    final JTextField from = new JTextField(10);
    final JTextField to = new JTextField(10);
    private final JLabel netSales = tile();
    private final JLabel grossProfit = tile();
    private final JLabel operatingProfit = tile();
    private final JLabel salesCount = tile();
    final SalesChart chart = new SalesChart();
    final JTextArea statement = new JTextArea();
    final DefaultTableModel sellers = readOnly("Product", "Quantity", "Revenue");
    final DefaultTableModel expenses = readOnly("Date", "Category", "Description", "Amount", "Reference");
    final JComboBox<Expense.Category> category = new JComboBox<>(Expense.Category.values());
    final JTextField description = new JTextField(18);
    final JTextField amount = new JTextField(10);
    final JTextField date = new JTextField(10);
    final JTextField reference = new JTextField(14);
    private FinancialReport report;
    private boolean syncing;

    ReportsScreen(Accounts accounts, SessionSource session) {
        this.accounts = accounts;
        this.session = session;

        JPanel range = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        range.setOpaque(false);
        range.add(new JLabel("Period"));
        range.add(period);
        range.add(new JLabel("From"));
        from.getAccessibleContext().setAccessibleName("From date");
        range.add(from);
        range.add(new JLabel("To"));
        to.getAccessibleContext().setAccessibleName("To date");
        range.add(to);
        range.add(button("Show", () -> runReport()));
        from.addActionListener(e -> runReport());
        to.addActionListener(e -> runReport());
        period.addActionListener(e -> {
            if (syncing) return;
            choosePeriod(period.getSelectedIndex());
            if (period.getSelectedIndex() != PERIODS.length - 1) runReport();
        });

        JPanel tiles = new JPanel(new GridLayout(1, 4, 12, 0));
        tiles.setOpaque(false);
        tiles.add(card("Net sales", netSales));
        tiles.add(card("Gross profit", grossProfit));
        tiles.add(card("Operating profit", operatingProfit));
        tiles.add(card("Sales", salesCount));

        JPanel north = new JPanel(new BorderLayout(0, 12));
        north.setOpaque(false);
        north.add(range, BorderLayout.NORTH);
        north.add(tiles, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        JTabbedPane tabs = new JTabbedPane();
        JPanel chartTab = section("Net sales by day");
        chartTab.add(chart, BorderLayout.CENTER);
        tabs.addTab("Chart", chartTab);

        JPanel statementTab = section(null);
        statement.setEditable(false);
        statement.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        statement.getAccessibleContext().setAccessibleName("Profit and loss statement");
        statementTab.add(new JScrollPane(statement), BorderLayout.CENTER);
        tabs.addTab("Profit and loss", statementTab);

        JPanel sellerTab = section(null);
        sellerTab.add(new JScrollPane(table(sellers)), BorderLayout.CENTER);
        tabs.addTab("Best sellers", sellerTab);

        JPanel expenseTab = new JPanel(new BorderLayout(16, 0));
        expenseTab.setOpaque(false);
        JPanel list = section("Expenses in these dates");
        list.add(new JScrollPane(table(expenses)), BorderLayout.CENTER);
        expenseTab.add(list, BorderLayout.CENTER);
        JPanel add = section("Record an expense");
        category.setRenderer((list1, value, index, selected, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list1, value == null ? "" : label(value), index, selected, focus));
        add.add(form("Category", category, "Description", description, "Amount", amount,
                "Date (yyyy-mm-dd)", date, "Payment reference", reference), BorderLayout.CENTER);
        add.add(button("Record expense", () -> recordExpense()), BorderLayout.SOUTH);
        add.setPreferredSize(new Dimension(320, 300));
        expenseTab.add(add, BorderLayout.EAST);
        tabs.addTab("Expenses", expenseTab);
        add(tabs, BorderLayout.CENTER);
        choosePeriod(1);
    }

    private static JLabel tile() {
        JLabel value = new JLabel(" ");
        value.setFont(value.getFont().deriveFont(Font.BOLD, 20f));
        value.setForeground(new Color(24, 55, 49));
        return value;
    }

    private static JPanel card(String title, JLabel value) {
        JPanel card = section(null);
        JLabel caption = new JLabel(title);
        caption.setForeground(new Color(90, 90, 90));
        card.add(caption, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        return card;
    }

    /** Fills the date fields for a preset period; the last one leaves them for typing. */
    void choosePeriod(int index) {
        LocalDate today = LocalDate.now();
        LocalDate start;
        switch (index) {
            case 0:
                start = today;
                break;
            case 1:
                start = today.minusDays(6);
                break;
            case 2:
                start = today.minusDays(29);
                break;
            case 3:
                start = today.withDayOfMonth(1);
                break;
            case 4:
                start = today.minusMonths(1).withDayOfMonth(1);
                break;
            default:
                start = null;
                break;
        }
        if (start == null) return;
        LocalDate end = index == 4 ? today.withDayOfMonth(1).minusDays(1) : today;
        syncing = true;
        period.setSelectedIndex(index);
        syncing = false;
        from.setText(start.toString());
        to.setText(end.toString());
    }

    @Override
    public void refresh() {
        if (date.getText().isBlank()) date.setText(LocalDate.now().toString());
        runReport();
    }

    private static LocalDate day(JTextField field, String label) {
        try {
            return LocalDate.parse(field.getText().strip());
        } catch (DateTimeParseException invalid) {
            throw new IllegalArgumentException(label + ": use the form 2026-12-19.");
        }
    }

    /** Runs the report for the dates in the fields. */
    void runReport() {
        try {
            LocalDate start = day(from, "From"), end = day(to, "To");
            String currency = accounts.currency();
            report = accounts.report(session.get(), start, end);
            chart.show(accounts.salesByDay(session.get(), start, end), currency);
            netSales.setText(Money.money(report.netSales()) + " " + currency);
            grossProfit.setText(Money.money(report.grossProfit()) + "  (" + report.grossMarginPercent() + "%)");
            operatingProfit.setText(Money.money(report.operatingProfit()) + " " + currency);
            operatingProfit.setForeground(report.operatingProfit().signum() < 0 ? ERROR : new Color(24, 55, 49));
            salesCount.setText(report.getSalesCount() + "  |  avg " + Money.money(report.averageSale()));
            statement.setText(report.format(currency));
            statement.setCaretPosition(0);
            sellers.setRowCount(0);
            for (FinancialReport.ProductLine line : report.getTopProducts())
                sellers.addRow(new Object[]{line.getProduct(), line.getQuantity().stripTrailingZeros().toPlainString(),
                        Money.money(line.getRevenue())});
            expenses.setRowCount(0);
            for (Accounts.ExpenseView expense : accounts.expenses(session.get(), start, end))
                expenses.addRow(new Object[]{expense.getDate(), label(expense.getCategory()), expense.getDescription(),
                        Money.money(expense.getAmount()), expense.getPaymentReference()});
            report(" ", false);
        } catch (RuntimeException refused) {
            report(POSScreen.message(refused), true);
        }
    }

    private static String label(Expense.Category category) {
        String name = category.name().toLowerCase(Locale.ROOT);
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    void recordExpense() {
        save("Expense recorded.", () -> {
            BigDecimal value = Money.parse(amount.getText());
            LocalDate when = date.getText().isBlank() ? LocalDate.now() : day(date, "Date");
            accounts.recordExpense(session.get(), (Expense.Category) category.getSelectedItem(),
                    description.getText(), value, when, reference.getText());
            description.setText("");
            amount.setText("");
            reference.setText("");
        });
    }

    FinancialReport currentReport() { return report; }
}
