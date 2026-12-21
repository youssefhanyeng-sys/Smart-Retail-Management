package ui.gui;

import order.OrderStatus;
import receipt.Receipt;
import store.LiveStore;
import store.StaffSession;
import transaction.returns.Return;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** Refunds on the saved store. A second manager or owner approves with their own password. */
final class LiveRefundScreen extends JPanel {
    /** What the approving manager entered. The password array is cleared after use. */
    record Approval(String username, char[] password, boolean terminalApproved) {}

    interface Approver {
        // Return null when the refund is cancelled.
        Approval ask(LiveStore.RefundQuote quote);
    }

    private final LiveStore store;
    private final Supplier<StaffSession> session;
    private final ScreenController controller;
    private final DefaultListModel<Receipt> recent = new DefaultListModel<>();
    private final JList<Receipt> receipts = new JList<>(recent);
    private final JTextField number = new JTextField(8);
    private final JLabel summary = new JLabel(" ");
    private final JTextField reason = new JTextField();
    private final JButton review = new JButton("Review refund");
    private final DefaultTableModel lines = new DefaultTableModel(
            new String[]{"Line", "Item", "Sold", "Refunded", "Refund now"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return column == 4; }
    };
    private final JTable items = new JTable(lines);
    private LiveStore.RefundableSale sale;
    // Tests replace the approval window.
    Approver approver = this::askManager;

    LiveRefundScreen(LiveStore store, Supplier<StaffSession> session, ScreenController controller) {
        super(new BorderLayout(16, 0));
        this.store = store;
        this.session = session;
        this.controller = controller;
        setOpaque(false);

        JPanel left = Theme.card(new BorderLayout(0, 10), 16, 16);
        JPanel find = new JPanel(new BorderLayout(6, 0));
        find.setOpaque(false);
        JLabel receiptLbl = new JLabel("Receipt #");
        receiptLbl.setFont(Theme.font(Font.BOLD, 12.5f));
        receiptLbl.setForeground(Theme.TEXT);
        find.add(receiptLbl, BorderLayout.WEST);
        Theme.styleField(number);
        number.getAccessibleContext().setAccessibleName("Receipt number");
        find.add(number, BorderLayout.CENTER);
        JButton open = Theme.primaryButton("Find");
        open.addActionListener(e -> runAction(() -> openReceipt(Integer.parseInt(number.getText().strip()))));
        number.addActionListener(e -> open.doClick());
        find.add(open, BorderLayout.EAST);
        left.add(find, BorderLayout.NORTH);
        receipts.setFixedCellHeight(38);
        receipts.setFont(Theme.font(Font.PLAIN, 12.5f));
        receipts.setSelectionBackground(Theme.INK_SOFT);
        receipts.setSelectionForeground(Theme.INK);
        receipts.setCellRenderer((list, receipt, index, selected, focus) -> {
            JLabel row = (JLabel) new DefaultListCellRenderer()
                    .getListCellRendererComponent(list, "Receipt #" + receipt.getReceiptNumber() + "   ·   "
                            + receipt.getCustomerName() + "   ·   " + Money.money(receipt.getTotal()), index, selected, false);
            row.setBorder(new EmptyBorder(0, 10, 0, 10));
            return row;
        });
        receipts.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting() && receipts.getSelectedValue() != null)
                runAction(() -> openReceipt(receipts.getSelectedValue().getReceiptNumber()));
        });
        JScrollPane list = Theme.styleScroll(new JScrollPane(receipts));
        list.setPreferredSize(new Dimension(280, 300));
        left.add(list, BorderLayout.CENTER);
        add(left, BorderLayout.WEST);

        JPanel right = Theme.card(new BorderLayout(0, 12), 16, 18);
        summary.setFont(Theme.font(Font.BOLD, 14f));
        summary.setForeground(Theme.INK);
        summary.putClientProperty("html.disable", true);
        right.add(summary, BorderLayout.NORTH);
        Theme.styleTable(items);
        right.add(Theme.styleScroll(new JScrollPane(items)), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(10, 0));
        bottom.setOpaque(false);
        JLabel reasonLbl = new JLabel("Reason");
        reasonLbl.setFont(Theme.font(Font.BOLD, 12.5f));
        reasonLbl.setForeground(Theme.TEXT);
        bottom.add(reasonLbl, BorderLayout.WEST);
        Theme.styleField(reason);
        bottom.add(reason, BorderLayout.CENTER);
        Theme.stylePrimaryButton(review);
        review.addActionListener(e -> runAction(this::reviewRefund));
        bottom.add(review, BorderLayout.EAST);
        right.add(bottom, BorderLayout.SOUTH);
        add(right, BorderLayout.CENTER);
    }

    void refresh() {
        if (!allowed()) return;
        recent.clear();
        try {
            store.receipts(session.get()).stream().limit(50).forEach(recent::addElement);
        } catch (RuntimeException failure) {
            controller.showError(LivePOSScreen.message(failure));
        }
        if (sale != null) {
            int current = sale.receipt().getReceiptNumber();
            sale = null;
            runAction(() -> openReceipt(current));
        } else {
            showSale();
        }
    }

    void openReceipt(int receiptNumber) {
        sale = store.findSale(session.get(), receiptNumber);
        number.setText(Integer.toString(receiptNumber));
        showSale();
    }

    private void showSale() {
        lines.setRowCount(0);
        reason.setText("");
        if (sale == null) {
            summary.setText("Find a receipt to refund items from it.");
            review.setEnabled(false);
            return;
        }
        for (LiveStore.RefundLine line : sale.lines()) {
            lines.addRow(new Object[]{line.saleLineId(), line.description(), line.sold().toPlainString(),
                    line.returned().toPlainString(), "0"});
        }
        boolean handedOver = sale.status() == OrderStatus.COMPLETED;
        summary.setText("Receipt " + sale.receipt().getReceiptNumber() + "   •   paid "
                + Money.money(sale.receipt().getTotal()) + " " + sale.receipt().getCurrency() + " by "
                + sale.paymentMethod() + "   •   refunded " + Money.money(sale.refunded())
                + (handedOver ? "" : "   •   hand the order over before refunding"));
        review.setEnabled(handedOver);
    }

    /** Builds the quantities from the table. Exposed for tests. */
    void setRefundQuantity(int row, int quantity) {
        lines.setValueAt(Integer.toString(quantity), row, 4);
    }

    void setReason(String text) { reason.setText(text); }

    void reviewRefund() {
        if (sale == null) throw new IllegalStateException("Find a receipt first.");
        if (items.isEditing()) items.getCellEditor().stopCellEditing();
        Map<Integer, BigDecimal> quantities = new LinkedHashMap<>();
        for (int row = 0; row < lines.getRowCount(); row++) {
            String text = lines.getValueAt(row, 4).toString().strip();
            int quantity;
            try {
                quantity = text.isEmpty() ? 0 : Integer.parseInt(text);
            } catch (NumberFormatException invalid) {
                throw new IllegalArgumentException("Refund quantities must be whole numbers.");
            }
            if (quantity < 0) throw new IllegalArgumentException("Refund quantities cannot be negative.");
            if (quantity > 0) quantities.put((Integer) lines.getValueAt(row, 0), BigDecimal.valueOf(quantity));
        }
        var quote = store.quoteRefund(session.get(), sale.receipt().getReceiptNumber(), quantities, reason.getText());
        Approval approval = approver.ask(quote);
        if (approval == null) return;
        Return refund;
        try {
            refund = store.refund(session.get(), quote, approval.username(), approval.password(),
                    approval.terminalApproved());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not save the refund. Nothing was recorded; check the data folder.");
        }
        openReceipt(quote.receiptNumber());
        controller.showError("Refunded " + Money.money(refund.getTotal()) + " " + sale.receipt().getCurrency()
                + " on receipt " + quote.receiptNumber() + ".");
    }

    private Approval askManager(LiveStore.RefundQuote quote) {
        JTextField user = new JTextField(16);
        JPasswordField password = new JPasswordField(16);
        JCheckBox terminal = new JCheckBox("Refund approved on the payment terminal");
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.add(new JLabel("Refund " + Money.money(quote.amount()) + " by " + quote.paymentMethod()
                + " for: " + quote.reason()));
        form.add(new JLabel("Manager or owner approval:"));
        form.add(new JLabel("Username"));
        form.add(user);
        form.add(new JLabel("Password"));
        form.add(password);
        if (!quote.paymentMethod().equals("CASH")) form.add(terminal);
        int answer = JOptionPane.showConfirmDialog(this, form, "Approve refund", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (answer != JOptionPane.OK_OPTION) return null;
        return new Approval(user.getText(), password.getPassword(), terminal.isSelected());
    }

    private boolean allowed() {
        return controller.currentScreen() == ScreenController.Screen.RETURNS && controller.checkAccess("returns");
    }

    private void runAction(Runnable action) {
        if (!allowed()) return;
        try {
            action.run();
        } catch (NumberFormatException invalid) {
            controller.showError("Enter a receipt number.");
        } catch (RuntimeException failure) {
            controller.showError(LivePOSScreen.message(failure));
        }
    }
}
