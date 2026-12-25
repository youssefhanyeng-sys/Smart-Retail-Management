package ui.gui;

import order.Order;
import order.OrderItem;
import order.OrderType;
import payment.*;
import product.DrinkVariant;
import receipt.Receipt;

import java.awt.*;
import java.math.BigDecimal;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;

/**
 * Takes payment for a priced basket. The cashier types the card or wallet terminal's
 * reference and confirms the terminal approved it. When the basket's discount needs a
 * manager, the manager or owner signs in here before the payment is taken.
 */
public final class CheckoutDialog extends JDialog {
    /** Charges the basket; the approver fields are null when no approval is needed. */
    interface Pay {
        Receipt pay(PaymentMethod method, String approverUsername, char[] approverPassword);
    }

    final JComboBox<String> method = new JComboBox<>(new String[]{"Cash", "Card", "Wallet"});
    final JTextField cash = new JTextField(12);
    final JTextField reference = new JTextField(12);
    final JCheckBox approved = new JCheckBox("Approved on the terminal");
    final JTextField approver = new JTextField(12);
    final JPasswordField approverPassword = new JPasswordField(12);
    final JLabel message = new JLabel(" ");
    final JButton pay = new JButton("Confirm payment");
    private final boolean needsApproval;
    private final String currency;
    private Receipt receipt;

    CheckoutDialog(Component parent, Order order, Pay checkout, String currency, boolean needsApproval,
                   String customerName) {
        super(SwingUtilities.getWindowAncestor(parent), "Checkout", ModalityType.APPLICATION_MODAL);
        this.currency = currency;
        this.needsApproval = needsApproval;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        Keys.closeOnEscape(this);
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBorder(new EmptyBorder(20, 20, 20, 20));
        setContentPane(panel);
        JTextArea summary = new JTextArea(8, 38);
        summary.setEditable(false);
        String kind = order.getType() == OrderType.DINE_IN
                ? "Dine in, table " + order.getTableSessionId() : "Takeaway";
        summary.append(kind + "   |   " + order.getPickupName()
                + (customerName == null ? "" : "   |   customer " + customerName) + "\n");
        for (OrderItem line : order.getItems()) {
            DrinkVariant size = line.getSelectedVariant();
            summary.append(line.getQuantity() + " x " + line.getProduct().getName()
                    + (size == null ? "" : " | " + size.getSizeName())
                    + "    " + Money.money(line.calculateSubtotal()) + " " + currency + "\n");
            if (!Money.describe(line).isEmpty()) summary.append("   " + Money.describe(line) + "\n");
        }
        if (order.getRedeemedPoints() > 0)
            summary.append(order.getRedeemedPoints() + " loyalty points used\n");
        summary.append("Discount " + Money.money(order.calculateDiscount())
                + "    Tax " + Money.money(order.calculateTax()) + " " + currency + "\n");
        summary.setCaretPosition(0);
        panel.add(new JScrollPane(summary), BorderLayout.CENTER);
        JPanel fields = new JPanel(new GridLayout(0, 1, 0, 6));
        JLabel due = new JLabel("Total due   " + Money.money(order.calculateTotal()) + " " + currency);
        due.setFont(due.getFont().deriveFont(Font.BOLD, 17f));
        fields.add(due);
        fields.add(method);
        JPanel tender = new JPanel(new CardLayout());
        JPanel cashRow = new JPanel(new BorderLayout(8, 0));
        cashRow.add(new JLabel("Cash received"), BorderLayout.WEST);
        cashRow.add(cash);
        tender.add(cashRow, "cash");
        JPanel electronic = new JPanel(new BorderLayout(8, 0));
        electronic.add(new JLabel("Terminal reference"), BorderLayout.WEST);
        electronic.add(reference, BorderLayout.CENTER);
        electronic.add(approved, BorderLayout.EAST);
        tender.add(electronic, "electronic");
        fields.add(tender);
        if (needsApproval) {
            JLabel note = new JLabel("This discount needs a manager or owner to sign in.");
            fields.add(note);
            JPanel who = new JPanel(new GridLayout(1, 4, 6, 0));
            who.add(new JLabel("Manager username"));
            who.add(approver);
            who.add(new JLabel("Password"));
            who.add(approverPassword);
            fields.add(who);
        }
        fields.add(message);
        method.addActionListener(e -> {
            ((CardLayout) tender.getLayout()).show(tender, method.getSelectedIndex() == 0 ? "cash" : "electronic");
            previewChange(order);
        });
        cash.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { previewChange(order); }
            public void removeUpdate(DocumentEvent e) { previewChange(order); }
            public void changedUpdate(DocumentEvent e) { previewChange(order); }
        });
        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        JButton cancel = new JButton("Back to basket");
        cancel.addActionListener(e -> dispose());
        buttons.add(cancel);
        buttons.add(pay);
        fields.add(buttons);
        pay.addActionListener(e -> confirm(checkout));
        getRootPane().setDefaultButton(pay);
        panel.add(fields, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(parent);
    }

    void confirm(Pay checkout) {
        if (receipt != null || !pay.isEnabled()) return;
        pay.setEnabled(false);
        char[] secret = needsApproval ? approverPassword.getPassword() : null;
        try {
            if (needsApproval && (approver.getText().isBlank() || secret.length == 0))
                throw new IllegalArgumentException("A manager or owner must sign in to approve this discount.");
            receipt = checkout.pay(payment(), needsApproval ? approver.getText().strip() : null, secret);
            dispose();
        } catch (RuntimeException invalid) {
            message.setText(POSScreen.message(invalid));
            pay.setEnabled(true);
        } finally {
            if (secret != null) java.util.Arrays.fill(secret, '\0');
            approverPassword.setText("");
        }
    }

    private void previewChange(Order order) {
        if (method.getSelectedIndex() != 0 || cash.getText().isBlank()) {
            message.setText(" ");
            return;
        }
        try {
            BigDecimal change = payment.CashPayment.parse(cash.getText()).calculateChange(order.calculateTotal());
            message.setText("Change due   " + Money.money(change) + " " + currency);
        } catch (IllegalArgumentException invalid) {
            message.setText(invalid.getMessage());
        }
    }

    private PaymentMethod payment() {
        String ref = reference.getText().strip();
        if (method.getSelectedIndex() != 0 && ref.isEmpty())
            throw new IllegalArgumentException("Enter the terminal's payment reference.");
        switch (method.getSelectedIndex()) {
            case 1:
                return new CardPayment(ref, approved.isSelected());
            case 2:
                return new DigitalWalletPayment("Wallet", ref, approved.isSelected());
            default:
                return payment.CashPayment.parse(cash.getText());
        }
    }

    Receipt receipt() { return receipt; }
}
