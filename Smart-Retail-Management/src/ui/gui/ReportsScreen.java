package ui.gui;

import reporting.training.SalesReport;
import reporting.training.TrainingReports;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.concurrent.ExecutionException;

/** Financial activity for one isolated training session. */
public final class ReportsScreen extends JPanel {
    private static final Color INK = new Color(24, 55, 49);
    private static final Color LOSS = new Color(157, 60, 42);
    private final TrainingReports reports;
    private final JTextField start = new JTextField(10), end = new JTextField(10);
    private final JButton export = new JButton("Export CSV");
    private final JLabel status = new JLabel(" ");
    private final JPanel content = new JPanel(new BorderLayout(0, 12));
    private SalesReport displayed;
    private boolean busy;

    public ReportsScreen(TrainingReports reports) {
        super(new BorderLayout(0, 10));
        this.reports = reports;
        setOpaque(false);
        content.setOpaque(false);
        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        controls.setOpaque(false);
        dateField(controls, "From", start);
        dateField(controls, "To", end);
        JButton apply = new JButton("Apply");
        apply.addActionListener(e -> displayFinancialReport());
        JButton today = new JButton("Today");
        today.addActionListener(e -> {
            String date = LocalDate.now().toString();
            start.setText(date);
            end.setText(date);
            displayFinancialReport();
        });
        controls.add(apply);
        controls.add(today);
        export.setEnabled(false);
        export.addActionListener(e -> exportReport());
        controls.add(export);
        add(controls, BorderLayout.NORTH);
        add(content);
        add(status, BorderLayout.SOUTH);
    }

    private void dateField(JPanel controls, String text, JTextField field) {
        JLabel label = new JLabel(text);
        label.setLabelFor(field);
        controls.add(label);
        controls.add(field);
        field.setText(LocalDate.now().toString());
        field.setToolTipText("YYYY-MM-DD (inclusive)");
        field.addActionListener(e -> displayFinancialReport());
        field.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { changed(); }
            public void removeUpdate(DocumentEvent e) { changed(); }
            public void changedUpdate(DocumentEvent e) { changed(); }
            private void changed() { clear("Apply the new dates to refresh the report."); }
        });
    }

    private void clear(String message) {
        displayed = null;
        export.setEnabled(false);
        content.removeAll();
        content.revalidate();
        content.repaint();
        status.setText(message);
    }

    public void displayFinancialReport() {
        clear(" ");
        try {
            displayed = reports.generate(LocalDate.parse(start.getText().strip()), LocalDate.parse(end.getText().strip()));
            var t = displayed.totals();
            JPanel cards = new JPanel(new GridLayout(1, 4, 8, 0));
            cards.setOpaque(false);
            cards.add(card("Net sales", t.netSales()));
            cards.add(card("Refunds before tax", t.refunds()));
            cards.add(card("Cost of goods", t.cost()));
            cards.add(card("Gross profit", t.grossProfit()));
            content.add(cards, BorderLayout.NORTH);

            JTabbedPane tabs = new JTabbedPane();
            tabs.addTab("Daily net sales", new JScrollPane(new SalesChart(displayed)));
            var daily = model("Date", "Orders", "Returns", "Gross", "Discounts", "Refunds", "Net sales", "Profit");
            displayed.daily().forEach((day, d) -> daily.addRow(new Object[]{day, d.orders(), d.returns(),
                    money(d.gross()), money(d.discounts()), money(d.refunds()), money(d.netSales()), money(d.grossProfit())}));
            tabs.addTab("Daily totals", table(daily));
            var products = model("Product ID", "Product", "Net units", "Net sales");
            displayed.products().forEach((id, p) -> products.addRow(new Object[]{id, p.name(),
                    p.units().stripTrailingZeros().toPlainString(), money(p.revenue())}));
            tabs.addTab("Products", table(products));
            var payments = model("Method", "Collected", "Refunded", "Net tax", "Net collected");
            displayed.payments().forEach((method, p) -> payments.addRow(new Object[]{method, money(p.collected()),
                    money(p.refunded()), money(p.netTax()), money(p.netCollected())}));
            tabs.addTab("Payments incl. tax", table(payments));
            content.add(tabs);
            content.add(new JLabel("Orders: " + t.orders() + "     Returns: " + t.returns()
                    + "     Gross sales: " + money(t.gross()) + "     Discounts: " + money(t.discounts())
                    + "     Net tax: " + money(t.netTax()) + "     Net collected: " + money(t.netCollected())), BorderLayout.SOUTH);
            status.setText("Training only  /  EGP  /  Operating profit unavailable without expenses and waste.");
            export.setEnabled(!busy && reports.canExport());
            content.revalidate();
            content.repaint();
        } catch (DateTimeParseException ex) {
            clear("Enter valid dates in YYYY-MM-DD format.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException ex) {
            clear(ex.getMessage());
        }
    }

    private static String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static JPanel card(String title, BigDecimal value) {
        JPanel panel = new JPanel(new BorderLayout(0, 4));
        panel.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        panel.setBackground(Color.WHITE);
        panel.add(new JLabel(title), BorderLayout.NORTH);
        JLabel amount = new JLabel(money(value));
        amount.setFont(amount.getFont().deriveFont(Font.BOLD, 21f));
        amount.setForeground(value.signum() < 0 ? LOSS : INK);
        panel.add(amount);
        return panel;
    }

    private static DefaultTableModel model(String... columns) {
        return new DefaultTableModel(columns, 0) {
            public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    private static JScrollPane table(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setFillsViewportHeight(true);
        return new JScrollPane(table);
    }

    boolean isBusy() { return busy; }

    private void exportReport() {
        if (busy || displayed == null || !reports.canExport()) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setSelectedFile(new java.io.File("training-" + displayed.from() + "-" + displayed.to() + ".csv"));
        if (chooser.showSaveDialog(this) == JFileChooser.APPROVE_OPTION) {
            Path path = chooser.getSelectedFile().toPath();
            if (!path.toString().toLowerCase(Locale.ROOT).endsWith(".csv"))
                path = path.resolveSibling(path.getFileName() + ".csv");
            exportTo(path);
        }
    }

    void exportTo(Path path) {
        if (busy || displayed == null) return;
        TrainingReports.Export job;
        try {
            job = reports.prepareExport(displayed, path);
        } catch (SecurityException denied) {
            clear(denied.getMessage());
            return;
        }
        busy = true;
        export.setEnabled(false);
        status.setText("Exporting report...");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws Exception {
                job.write();
                return null;
            }

            protected void done() {
                busy = false;
                export.setEnabled(displayed != null && reports.canExport());
                try {
                    get();
                    status.setText("Saved " + path.getFileName());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    status.setText("Export interrupted.");
                } catch (ExecutionException ex) {
                    status.setText(ex.getCause() instanceof FileAlreadyExistsException
                            ? "File already exists. Choose another name." : "Could not save the report. Check the destination.");
                }
            }
        }.execute();
    }

    private static final class SalesChart extends JPanel {
        private final SalesReport report;
        private final double scale;
        private final boolean negative;

        SalesChart(SalesReport report) {
            this.report = report;
            var values = report.daily().values();
            scale = values.stream().mapToDouble(t -> t.netSales().abs().doubleValue()).max().orElse(0);
            negative = values.stream().anyMatch(t -> t.netSales().signum() < 0);
            setBackground(Color.WHITE);
            setPreferredSize(new Dimension(480, Math.max(85, values.size() * 40 + 28)));
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            g.setColor(INK);
            if (report.daily().isEmpty()) {
                g.drawString("No sales or returns in this date range.", 20, 34);
                return;
            }
            int width = (getWidth() - 230) / (negative ? 2 : 1);
            int origin = 110 + (negative ? width : 0);
            int y = 16;
            for (var day : report.daily().entrySet()) {
                BigDecimal net = day.getValue().netSales();
                int bar = scale == 0 ? 0 : (int) Math.round(width * net.doubleValue() / scale);
                g.setColor(INK);
                g.drawString(day.getKey().toString(), 14, y + 15);
                g.setColor(net.signum() < 0 ? LOSS : INK);
                g.fillRoundRect(origin + Math.min(0, bar), y, Math.abs(bar), 20, 6, 6);
                g.drawString(money(net), getWidth() - 102, y + 15);
                g.setColor(Color.GRAY);
                g.drawLine(origin, y - 3, origin, y + 23);
                y += 40;
            }
        }
    }
}
