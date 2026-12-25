package ui.gui;

import order.OrderStatus;
import receipt.Receipt;
import store.LiveStore;
import transaction.returns.Return;

import java.awt.*;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;

/**
 * Receipts and refunds on the saved store: find a receipt by number or customer, reprint
 * or save it, and refund lines from it. A second manager or owner approves each refund
 * with their own password.
 */
final class ReturnManagementScreen extends JPanel {
    /** What the approving manager entered. The password array is cleared after use. */
    static class Approval {
        private final String username;
        private final char[] password;
        private final boolean terminalApproved;

        Approval(String username, char[] password, boolean terminalApproved) {
            this.username = username;
            this.password = password;
            this.terminalApproved = terminalApproved;
        }

        public String getUsername() {
            return username;
        }

        public char[] getPassword() {
            return password;
        }

        public boolean isTerminalApproved() {
            return terminalApproved;
        }
    }

    interface Approver {
        // Return null when the refund is cancelled.
        Approval ask(LiveStore.RefundQuote quote);
    }

    private final LiveStore store;
    private static final int MAX_SHOWN = 100;

    private final SessionSource session;
    private final ScreenController controller;
    private final DefaultListModel<Receipt> recent = new DefaultListModel<>();
    private final JList<Receipt> receipts = new JList<>(recent);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.ENGLISH);
    private final JTextField number = new JTextField(8);
    private final JTextArea preview = new JTextArea();
    private final JButton print = new JButton("Print…");
    private final JButton saveCopy = new JButton("Save text…");
    private final JTabbedPane tabs = new JTabbedPane();
    private final receipt.ReceiptService receiptService = new receipt.ReceiptService();
    private final List<Receipt> all = new ArrayList<>();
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
    Approver approver = refundQuote -> askManager(refundQuote);

    ReturnManagementScreen(LiveStore store, SessionSource session, ScreenController controller) {
        super(new BorderLayout(16, 0));
        this.store = store;
        this.session = session;
        this.controller = controller;
        setOpaque(false);

        JPanel left = Theme.card(new BorderLayout(0, 10), 16, 16);
        JPanel find = new JPanel(new BorderLayout(6, 0));
        find.setOpaque(false);
        JLabel receiptLbl = new JLabel("Receipt # or name");
        receiptLbl.setFont(Theme.font(Font.BOLD, 12.5f));
        receiptLbl.setForeground(Theme.TEXT);
        find.add(receiptLbl, BorderLayout.NORTH);
        Theme.styleField(number);
        number.getAccessibleContext().setAccessibleName("Receipt number or customer");
        find.add(number, BorderLayout.CENTER);
        JButton open = Theme.primaryButton("Find");
        open.addActionListener(e -> runAction(() -> search(number.getText())));
        number.addActionListener(e -> open.doClick());
        find.add(open, BorderLayout.EAST);
        left.add(find, BorderLayout.NORTH);
        receipts.setFixedCellHeight(38);
        receipts.setFont(Theme.font(Font.PLAIN, 12.5f));
        receipts.setSelectionBackground(Theme.INK_SOFT);
        receipts.setSelectionForeground(Theme.INK);
        receipts.setCellRenderer((list, receipt, index, selected, focus) -> {
            JLabel row = (JLabel) new DefaultListCellRenderer()
                    .getListCellRendererComponent(list, WHEN.format(receipt.getIssuedAt()) + "  #" + receipt.getReceiptNumber() + "   ·   "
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
        JPanel receiptTab = new JPanel(new BorderLayout(0, 8));
        receiptTab.setOpaque(false);
        preview.setEditable(false);
        preview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        preview.setMargin(new Insets(10, 14, 10, 14));
        preview.getAccessibleContext().setAccessibleName("Receipt");
        receiptTab.add(new JScrollPane(preview), BorderLayout.CENTER);
        JPanel copies = new JPanel(new GridLayout(1, 2, 8, 0));
        copies.setOpaque(false);
        print.addActionListener(e -> runAction(() -> printReceipt()));
        saveCopy.addActionListener(e -> runAction(() -> askSaveCopy()));
        copies.add(print);
        copies.add(saveCopy);
        receiptTab.add(copies, BorderLayout.SOUTH);
        tabs.addTab("Receipt", receiptTab);

        JPanel refundTab = new JPanel(new BorderLayout(0, 8));
        refundTab.setOpaque(false);
        items.setRowHeight(28);
        items.getTableHeader().setReorderingAllowed(false);
        refundTab.add(new JLabel("Type how many of each line to refund, then review."), BorderLayout.NORTH);
        refundTab.add(Theme.styleScroll(new JScrollPane(items)), BorderLayout.CENTER);
        JPanel bottom = new JPanel(new BorderLayout(8, 0));
        bottom.setOpaque(false);
        JLabel reasonLbl = new JLabel("Reason");
        reasonLbl.setFont(Theme.font(Font.BOLD, 12.5f));
        reasonLbl.setForeground(Theme.TEXT);
        bottom.add(reasonLbl, BorderLayout.WEST);
        Theme.styleField(reason);
        bottom.add(reason, BorderLayout.CENTER);
        Theme.stylePrimaryButton(review);
        review.addActionListener(e -> runAction(() -> reviewRefund()));
        bottom.add(review, BorderLayout.EAST);
        refundTab.add(bottom, BorderLayout.SOUTH);
        tabs.addTab("Refund", refundTab);
        right.add(tabs, BorderLayout.CENTER);
        add(right, BorderLayout.CENTER);
    }

    void refresh() {
        if (!allowed()) return;
        all.clear();
        try {
            all.addAll(store.receipts(session.get()));
        } catch (RuntimeException failure) {
            controller.showError(POSScreen.message(failure));
        }
        filter(number.getText());
        if (sale != null) {
            int current = sale.getReceipt().getReceiptNumber();
            sale = null;
            runAction(() -> openReceipt(current));
        } else {
            showSale();
        }
    }

    /** Shows up to 100 receipts whose number, customer or pickup name matches the text. */
    private void filter(String text) {
        String term = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        recent.clear();
        for (Receipt receipt : all) {
            if (recent.size() == MAX_SHOWN) break;
            if (term.isEmpty() || Integer.toString(receipt.getReceiptNumber()).equals(term)
                    || receipt.getCustomerName().toLowerCase(Locale.ROOT).contains(term)) {
                recent.addElement(receipt);
            }
        }
    }

    /** A receipt number opens that receipt; any other text filters the list by name. */
    void search(String text) {
        filter(text);
        String term = text == null ? "" : text.strip();
        if (term.matches("\\d+")) openReceipt(Integer.parseInt(term));
        else if (recent.isEmpty()) throw new IllegalArgumentException("No receipt matches \"" + term + "\".");
        else if (recent.size() == 1) openReceipt(recent.get(0).getReceiptNumber());
    }

    int listedReceipts() { return recent.size(); }
    String previewText() { return preview.getText(); }

    void openReceipt(int receiptNumber) {
        sale = store.findSale(session.get(), receiptNumber);
        showSale();
    }

    private void showSale() {
        lines.setRowCount(0);
        reason.setText("");
        boolean found = sale != null;
        print.setEnabled(found);
        saveCopy.setEnabled(found);
        preview.setText(found ? sale.getReceipt().formatReceipt() : "Pick a receipt to see it here.");
        preview.setCaretPosition(0);
        if (!found) {
            summary.setText("Find a receipt to reprint it or refund items from it.");
            review.setEnabled(false);
            return;
        }
        for (LiveStore.RefundLine line : sale.getLines()) {
            lines.addRow(new Object[]{line.getSaleLineId(), line.getDescription(), line.getSold().toPlainString(),
                    line.getReturned().toPlainString(), "0"});
        }
        boolean handedOver = sale.getStatus() == OrderStatus.COMPLETED;
        summary.setText("Receipt " + sale.getReceipt().getReceiptNumber() + "   •   paid "
                + Money.money(sale.getReceipt().getTotal()) + " " + sale.getReceipt().getCurrency() + " by "
                + sale.getPaymentMethod() + "   •   refunded " + Money.money(sale.getRefunded())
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
        LiveStore.RefundQuote quote = store.quoteRefund(session.get(), sale.getReceipt().getReceiptNumber(), quantities, reason.getText());
        Approval approval = approver.ask(quote);
        if (approval == null) return;
        Return refund;
        try {
            refund = store.refund(session.get(), quote, approval.getUsername(), approval.getPassword(),
                    approval.isTerminalApproved());
        } catch (IOException failure) {
            throw new IllegalStateException("Could not save the refund. Nothing was recorded; check the data folder.");
        }
        openReceipt(quote.getReceiptNumber());
        controller.showError("Refunded " + Money.money(refund.getTotal()) + " " + sale.getReceipt().getCurrency()
                + " on receipt " + quote.getReceiptNumber() + ".");
    }

    private void printReceipt() {
        if (sale == null) return;
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            if (job.getPrintService() == null && PrinterJob.lookupPrintServices().length == 0)
                throw new IllegalStateException("No printer was found. Save a text copy instead.");
            job.setJobName("Receipt " + sale.getReceipt().getReceiptNumber());
            job.setPrintable(receiptService.printableReceipt(sale.getReceipt()));
            if (!job.printDialog()) return;
            job.print();
            controller.showError("Receipt " + sale.getReceipt().getReceiptNumber() + " sent to the printer.");
        } catch (PrinterException failed) {
            throw new IllegalStateException("Printing failed. Save a text copy instead.");
        } catch (HeadlessException failed) {
            throw new IllegalStateException("Printing failed. Save a text copy instead.");
        }
    }

    private void askSaveCopy() {
        if (sale == null) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save a copy of the receipt");
        chooser.setSelectedFile(new File("receipt-" + sale.getReceipt().getReceiptNumber() + ".txt"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path file = chooser.getSelectedFile().toPath();
        if (!file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt"))
            file = file.resolveSibling(file.getFileName() + ".txt");
        saveCopy(file);
    }

    /** Writes the open receipt as text to a new file. Exposed for tests. */
    void saveCopy(Path file) {
        if (sale == null) throw new IllegalStateException("Pick a receipt first.");
        try {
            receiptService.exportReceipt(sale.getReceipt(), file);
        } catch (java.nio.file.FileAlreadyExistsException exists) {
            throw new IllegalStateException("That file already exists. Choose another name.");
        } catch (IOException failure) {
            throw new IllegalStateException("Could not save the copy. Check the folder.");
        }
        controller.showError("Saved receipt " + sale.getReceipt().getReceiptNumber() + " to " + file.getFileName() + ".");
    }

    private Approval askManager(LiveStore.RefundQuote quote) {
        JTextField user = new JTextField(16);
        JPasswordField password = new JPasswordField(16);
        JCheckBox terminal = new JCheckBox("Refund approved on the payment terminal");
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.add(new JLabel("Refund " + Money.money(quote.getAmount()) + " by " + quote.getPaymentMethod()
                + " for: " + quote.getReason()));
        form.add(new JLabel("Manager or owner approval:"));
        form.add(new JLabel("Username"));
        form.add(user);
        form.add(new JLabel("Password"));
        form.add(password);
        if (!quote.getPaymentMethod().equals("CASH")) form.add(terminal);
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
            controller.showError(POSScreen.message(failure));
        }
    }
}
