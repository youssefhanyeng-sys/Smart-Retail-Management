package ui.gui;

import order.Order;
import payment.*;
import receipt.Receipt;
import ui.console.DemoShop;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.util.function.Function;

public final class CheckoutDialog extends JDialog {
    private final JComboBox<String> method;
    private final JTextField cash = new JTextField(12);
    private final JTextField reference = new JTextField(12);
    private final JCheckBox approved;
    private final JLabel message = new JLabel(" ");
    private final JButton pay = new JButton("Confirm payment");
    private final boolean live;
    private final String currency;
    private Receipt receipt;

    CheckoutDialog(Component parent, Order order, Function<PaymentMethod, Receipt> checkout) {
        this(parent, order, checkout, "EGP", false);
    }

    /**
     * In a live store the cashier types the card or wallet terminal's reference and
     * confirms the terminal approved it; training simulates both.
     */
    CheckoutDialog(Component parent, Order order, Function<PaymentMethod, Receipt> checkout,
                   String currency, boolean live) {
        super(SwingUtilities.getWindowAncestor(parent), live ? "Checkout" : "Training checkout",
                ModalityType.APPLICATION_MODAL);
        this.live = live;
        this.currency = currency;
        method = new JComboBox<>(live ? new String[]{"Cash", "Card", "Wallet"}
                : new String[]{"Cash", "Simulated card", "Simulated wallet"});
        approved = new JCheckBox(live ? "Approved on the terminal" : "Simulate approval", !live);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBorder(new EmptyBorder(20, 20, 20, 20));
        setContentPane(panel);
        JTextArea summary = new JTextArea(7, 36);
        summary.setEditable(false);
        summary.append("Takeaway" + (live ? "" : " " + order.getOrderNumber()) + "   •   " + order.getPickupName() + "\n");
        for (var line : order.getItems()) {
            var size = line.getSelectedVariant();
            summary.append(line.getQuantity() + " × " + line.getProduct().getName()
                    + (size == null ? "" : " • " + size.getSizeName())
                    + "    " + POSScreen.money(line.calculateSubtotal()) + " " + currency + "\n");
            if (!POSScreen.describe(line).isEmpty()) summary.append("   " + POSScreen.describe(line) + "\n");
        }
        summary.append("Discount " + POSScreen.money(order.calculateDiscount())
                + "    Tax " + POSScreen.money(order.calculateTax()) + " " + currency + "\n");
        summary.setCaretPosition(0);
        panel.add(new JScrollPane(summary), BorderLayout.CENTER);
        JPanel fields = new JPanel(new GridLayout(0, 1, 0, 6));
        fields.add(new JLabel("Total due   " + POSScreen.money(order.calculateTotal()) + " " + currency));
        fields.add(method);
        JPanel tender = new JPanel(new CardLayout());
        JPanel cashRow = new JPanel(new BorderLayout(8, 0));
        cashRow.add(new JLabel("Cash received"), BorderLayout.WEST);
        cashRow.add(cash);
        tender.add(cashRow, "cash");
        JPanel electronic = new JPanel(new BorderLayout(8, 0));
        if (live) {
            electronic.add(new JLabel("Terminal reference"), BorderLayout.WEST);
            electronic.add(reference, BorderLayout.CENTER);
            electronic.add(approved, BorderLayout.EAST);
        } else {
            electronic.add(approved);
        }
        tender.add(electronic, "electronic");
        fields.add(tender);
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
        JButton cancel = new JButton("Back to basket");
        cancel.addActionListener(e -> dispose());
        fields.add(cancel);
        fields.add(pay);
        pay.addActionListener(e -> {
            if (receipt != null || !pay.isEnabled()) return;
            pay.setEnabled(false);
            try {
                receipt = checkout.apply(payment(order.getOrderId()));
                dispose();
            } catch (IllegalArgumentException | IllegalStateException | SecurityException invalid) {
                message.setText(invalid.getMessage());
                pay.setEnabled(true);
            }
        });
        panel.add(fields, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(parent);
    }

    private void previewChange(Order order) {
        if (method.getSelectedIndex() != 0 || cash.getText().isBlank()) {
            message.setText(" ");
            return;
        }
        try {
            var change = DemoShop.cashPayment(cash.getText()).calculateChange(order.calculateTotal());
            message.setText("Change due   " + POSScreen.money(change) + " " + currency);
        } catch (IllegalArgumentException invalid) {
            message.setText(invalid.getMessage());
        }
    }

    private PaymentMethod payment(int orderId) {
        String ref = live ? reference.getText().strip() : "DEMO-" + orderId;
        if (live && method.getSelectedIndex() != 0 && ref.isEmpty())
            throw new IllegalArgumentException("Enter the terminal's payment reference.");
        return switch (method.getSelectedIndex()) {
            case 1 -> new CardPayment(ref, approved.isSelected());
            case 2 -> new DigitalWalletPayment(live ? "Wallet" : "Demo wallet", ref, approved.isSelected());
            default -> DemoShop.cashPayment(cash.getText());
        };
    }

    Receipt receipt() { return receipt; }
}
