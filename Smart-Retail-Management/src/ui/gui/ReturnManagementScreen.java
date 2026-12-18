package ui.gui;

import order.OrderStatus;
import receipt.Receipt;
import ui.console.DemoShop;
import ui.console.DemoShop.RefundQuote;
import ui.console.DemoShop.ReturnSale;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

import static ui.gui.POSScreen.money;

/** Training returns only. The original receipt and posted refunds remain read-only. */
public final class ReturnManagementScreen extends ManagementScreen {
    private static final Color INK = new Color(24, 55, 49);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private final DemoShop shop;
    private final ScreenController controller;
    private final JComboBox<String> field = new JComboBox<>(new String[]{"Receipt #", "Sale #", "Order #"});
    private final JTextField query = new JTextField(8);
    private final DefaultListModel<Receipt> model = new DefaultListModel<>();
    private final JList<Receipt> receipts = new JList<>(model);
    private final JLabel title = new JLabel();
    private final JLabel summary = new JLabel();
    private final JLabel message = new JLabel(" ");
    private final JTextArea history = new JTextArea();
    private final JTextField reason = new JTextField();
    private final JButton review = new JButton("Review refund");
    private ReturnSale sale;
    private boolean reviewing;
    private final DefaultTableModel lines = new DefaultTableModel(
            new String[]{"Item", "Sold", "Returned", "Left", "Return qty"}, 0) {
        @Override public boolean isCellEditable(int row, int column) {
            return column == 4 && !reviewing && sale != null && sale.status() == OrderStatus.COMPLETED
                    && sale.lines().get(row).remaining() > 0;
        }
    };
    private final JTable items = new JTable(lines);

    ReturnManagementScreen(DemoShop shop, ScreenController controller) {
        this.shop = shop;
        this.controller = controller;
        setLayout(new BorderLayout(14, 10));
        setOpaque(false);
        add(lookupPanel(), BorderLayout.WEST);
        add(returnPanel(), BorderLayout.CENTER);
        message.putClientProperty("html.disable", true);
        message.setForeground(INK);
        add(message, BorderLayout.SOUTH);
    }

    private JPanel lookupPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.setPreferredSize(new Dimension(215, 365));
        JPanel search = new JPanel(new GridLayout(2, 2, 6, 6));
        search.setOpaque(false);
        query.getAccessibleContext().setAccessibleName("Original sale lookup");
        query.addActionListener(e -> displayRecords());
        JButton find = new JButton("Search");
        find.addActionListener(e -> displayRecords());
        JButton all = new JButton("Show all");
        all.addActionListener(e -> {
            query.setText("");
            displayRecords();
        });
        search.add(field);
        search.add(query);
        search.add(find);
        search.add(all);
        panel.add(search, BorderLayout.NORTH);
        receipts.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        receipts.setCellRenderer((list, receipt, index, selected, focus) -> {
            JPanel row = new JPanel(new GridLayout(2, 1, 0, 5));
            row.setBorder(new EmptyBorder(10, 10, 10, 10));
            row.setBackground(selected ? INK : Color.WHITE);
            JLabel id = new JLabel("Receipt #" + receipt.getReceiptNumber() + "   ·   Sale #" + receipt.getSaleId());
            JLabel detail = new JLabel(TIME.format(receipt.getIssuedAt()) + "   " + money(receipt.getTotal()) + " EGP");
            id.setForeground(selected ? Color.WHITE : INK);
            detail.setForeground(selected ? Color.WHITE : Color.DARK_GRAY);
            row.add(id);
            row.add(detail);
            return row;
        });
        receipts.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) loadSale();
        });
        panel.add(new JScrollPane(receipts), BorderLayout.CENTER);
        return panel;
    }

    private JPanel returnPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        JPanel header = new JPanel(new GridLayout(0, 1, 0, 5));
        header.setOpaque(false);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        title.setForeground(INK);
        header.add(title);
        header.add(summary);
        header.add(new JLabel("Enter whole quantities in the Return qty column."));
        panel.add(header, BorderLayout.NORTH);

        items.setRowHeight(30);
        items.getTableHeader().setReorderingAllowed(false);
        items.putClientProperty("terminateEditOnFocusLost", true);
        int[] widths = {210, 42, 76, 42, 82};
        for (int i = 0; i < widths.length; i++) items.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        var editor = new DefaultCellEditor(new JTextField());
        editor.setClickCountToStart(1);
        items.setDefaultEditor(Object.class, editor);
        JScrollPane table = new JScrollPane(items);
        table.setPreferredSize(new Dimension(470, 120));
        JPanel body = new JPanel(new GridLayout(2, 1, 0, 10));
        body.setOpaque(false);
        body.add(table);
        history.setEditable(false);
        history.setLineWrap(true);
        history.setWrapStyleWord(true);
        history.setMargin(new Insets(8, 10, 8, 10));
        history.getAccessibleContext().setAccessibleName("Refund history");
        body.add(new JScrollPane(history));
        panel.add(body, BorderLayout.CENTER);

        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.setOpaque(false);
        JLabel label = new JLabel("Reason for return");
        label.setLabelFor(reason);
        form.add(label);
        form.add(reason);
        review.setBackground(INK);
        review.setForeground(Color.WHITE);
        review.addActionListener(e -> reviewRefund());
        form.add(review);
        panel.add(form, BorderLayout.SOUTH);
        return panel;
    }

    private boolean authorized() {
        if (controller.currentScreen() != Screen.RETURNS) return false;
        if (controller.checkAccess("returns")) return true;
        controller.refreshCurrentScreen();
        model.clear();
        return false;
    }

    void openReceipt(int number) {
        controller.navigateTo("returns");
        if (!authorized()) return;
        field.setSelectedIndex(0);
        query.setText(Integer.toString(number));
        displayRecords();
    }

    public void displayRecords() {
        if (!authorized()) return;
        String term = query.getText().strip();
        model.clear();
        for (Receipt receipt : shop.receipts()) {
            int number = switch (field.getSelectedIndex()) {
                case 1 -> receipt.getSaleId();
                case 2 -> receipt.getOrderNumber();
                default -> receipt.getReceiptNumber();
            };
            if (term.isEmpty() || term.equals(Integer.toString(number))) model.addElement(receipt);
        }
        if (model.isEmpty()) loadSale();
        else receipts.setSelectedIndex(0);
    }

    private void loadSale() {
        if (items.isEditing()) items.getCellEditor().cancelCellEditing();
        sale = null;
        lines.setRowCount(0);
        reason.setText("");
        reason.setEnabled(false);
        review.setEnabled(false);
        history.setText("");
        title.setText("No matching sale");
        summary.setText(" ");
        message.setText("Search for an original sale or complete a checkout.");
        Receipt receipt = receipts.getSelectedValue();
        if (receipt == null || !authorized()) return;
        sale = shop.returnSale(receipt.getReceiptNumber());
        title.setText("Order #" + receipt.getOrderNumber() + "   •   " + sale.status()
                + "   •   " + receipt.getPayment().getPaymentMethod());
        summary.setText("Paid " + money(receipt.getTotal()) + " EGP     Refunded " + money(sale.refunded()) + " EGP");
        for (var line : sale.lines()) {
            lines.addRow(new Object[]{line.description(), line.sold(), line.returned(), line.remaining(), "0"});
        }
        history.setText(sale.history().isEmpty() ? "No previous refunds." : "Refund history\n");
        for (var refund : sale.history()) {
            history.append("#" + refund.getTransactionId() + "   " + TIME.format(refund.getTimestamp())
                    + "   " + money(refund.getTotal()) + " EGP   •   " + refund.getReason() + "\n");
            for (var item : refund.getItems()) {
                var line = sale.lines().stream().filter(l -> l.id() == item.getOriginalSaleLineId()).findFirst().orElseThrow();
                history.append("  " + item.getReturnedQuantity() + " × " + line.description()
                        + "   " + money(item.getRefundAmount()) + " EGP\n");
            }
        }
        history.setCaretPosition(0);
        if (sale.status() != OrderStatus.COMPLETED) message.setText("Complete delivery before a return.");
        else if (sale.lines().stream().noneMatch(l -> l.remaining() > 0)) message.setText("All items returned.");
        else {
            reason.setEnabled(true);
            review.setEnabled(!reviewing);
            message.setText("Training only. Refunds use the original payment method. Food is not restocked.");
        }
    }

    private Map<Integer, Integer> quantities() {
        Map<Integer, Integer> selected = new LinkedHashMap<>();
        for (int i = 0; i < lines.getRowCount(); i++) {
            String input = lines.getValueAt(i, 4).toString().strip();
            if (input.isEmpty()) continue;
            int quantity = Integer.parseInt(input);
            if (quantity != 0) selected.put(sale.lines().get(i).id(), quantity);
        }
        return selected;
    }

    private boolean confirm(RefundQuote quote) {
        StringBuilder text = new StringBuilder("Receipt #" + quote.receipt() + "   •   "
                + sale.receipt().getPayment().getPaymentMethod() + "\n");
        for (var line : sale.lines()) {
            Integer quantity = quote.quantities().get(line.id());
            if (quantity != null) text.append("\n").append(quantity).append(" × ").append(line.description());
        }
        text.append("\n\nReason: ").append(quote.reason())
                .append("\nRefund: ").append(money(quote.amount())).append(" EGP")
                .append("\nIncluded tax: ").append(money(quote.tax())).append(" EGP")
                .append("\nPoints to reverse: ").append(quote.points())
                .append("\n\nServed food stays out of inventory.");
        JTextArea preview = new JTextArea(text.toString(), 13, 36);
        preview.setEditable(false);
        preview.setLineWrap(true);
        preview.setWrapStyleWord(true);
        preview.setCaretPosition(0);
        String[] options = {"Cancel", "Simulate manager approval"};
        return JOptionPane.showOptionDialog(this, new JScrollPane(preview), "Review training refund",
                JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, options, options[0]) == 1;
    }

    private void reviewRefund() {
        if (reviewing || !authorized() || sale == null || !review.isEnabled()) return;
        if (items.isEditing() && !items.getCellEditor().stopCellEditing()) return;
        reviewing = true;
        review.setEnabled(false);
        try {
            int receipt = sale.receipt().getReceiptNumber();
            var quote = shop.quoteRefund(receipt, quantities(), reason.getText());
            if (!confirm(quote) || !authorized() || sale == null || sale.receipt().getReceiptNumber() != receipt) return;
            var posted = shop.postRefund(quote, true);
            loadSale();
            message.setText("Refund #" + posted.getTransactionId() + " recorded for " + money(posted.getTotal())
                    + " EGP. Reversed " + quote.points() + " points.");
        } catch (NumberFormatException invalid) {
            message.setText("Use whole numbers for return quantities.");
        } catch (IllegalArgumentException | IllegalStateException | SecurityException invalid) {
            message.setText(invalid.getMessage());
        } finally {
            reviewing = false;
            review.setEnabled(reason.isEnabled());
        }
    }
}
