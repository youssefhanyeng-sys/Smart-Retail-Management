package ui.gui;

import order.OrderStatus;
import ui.console.DemoShop.OrderView;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** A read-only order ledger with explicit actions for the single active POS draft. */
public final class OrderManagementScreen extends ManagementScreen {
    private static final Color INK = new Color(24, 55, 49);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.ENGLISH);
    private final ScreenController controller;
    private final Supplier<List<OrderView>> source;
    private final IntConsumer cancelDraft;
    private final IntConsumer openReceipt;
    private final JComboBox<String> status = new JComboBox<>();
    private final JComboBox<String> field = new JComboBox<>(new String[]{"Order #", "Receipt #", "Pickup name"});
    private final JTextField query = new JTextField(14);
    private final DefaultListModel<OrderView> model = new DefaultListModel<>();
    private final JList<OrderView> orders = new JList<>(model);
    private final JLabel title = new JLabel();
    private final JLabel count = new JLabel();
    private final JTextArea details = new JTextArea();
    private final JButton till = new JButton("New order");
    private final JButton cancel = new JButton("Cancel draft");
    private final JButton receipt = new JButton("View receipt");
    private final JButton kitchen = new JButton("Open kitchen");
    private final JButton returns = new JButton("Return items");
    private final IntConsumer openReturns;

    OrderManagementScreen(ScreenController controller, Supplier<List<OrderView>> source,
                          IntConsumer cancelDraft, IntConsumer openReceipt, IntConsumer openReturns) {
        this.controller = controller;
        this.source = source;
        this.cancelDraft = cancelDraft;
        this.openReceipt = openReceipt;
        this.openReturns = openReturns;
        setLayout(new BorderLayout(14, 12));
        setOpaque(false);
        add(filters(), BorderLayout.NORTH);
        add(orderList(), BorderLayout.WEST);
        add(detailPanel(), BorderLayout.CENTER);
    }

    private JPanel filters() {
        JPanel panel = new JPanel(new BorderLayout(8, 0));
        panel.setOpaque(false);
        status.addItem("All statuses");
        for (OrderStatus value : OrderStatus.values()) status.addItem(value.name());
        status.addActionListener(e -> displayRecords());
        JPanel selectors = new JPanel(new GridLayout(1, 2, 6, 0));
        selectors.setOpaque(false);
        selectors.add(status);
        selectors.add(field);
        panel.add(selectors, BorderLayout.WEST);
        query.getAccessibleContext().setAccessibleName("Order number, pickup name or receipt number");
        query.addActionListener(e -> displayRecords());
        panel.add(query, BorderLayout.CENTER);
        JPanel actions = new JPanel(new GridLayout(1, 2, 6, 0));
        actions.setOpaque(false);
        JButton search = new JButton("Search");
        search.addActionListener(e -> displayRecords());
        JButton reset = new JButton("Show all");
        reset.addActionListener(e -> {
            query.setText("");
            field.setSelectedIndex(0);
            if (status.getSelectedIndex() == 0) displayRecords();
            else status.setSelectedIndex(0);
        });
        actions.add(search);
        actions.add(reset);
        panel.add(actions, BorderLayout.EAST);
        return panel;
    }

    private JPanel orderList() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        panel.setPreferredSize(new Dimension(275, 340));
        orders.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        orders.setCellRenderer((list, order, index, selected, focus) -> {
            JPanel row = new JPanel(new GridLayout(2, 1, 0, 5));
            row.setBorder(new EmptyBorder(10, 12, 10, 12));
            row.setBackground(selected ? INK : Color.WHITE);
            JLabel id = new JLabel("Order #" + order.number() + "   •   " + order.status());
            JLabel who = new JLabel(DATE.format(order.created()) + "    " + order.pickup());
            id.setForeground(selected ? Color.WHITE : INK);
            who.setForeground(selected ? Color.WHITE : Color.DARK_GRAY);
            row.add(id);
            row.add(who);
            return row;
        });
        orders.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) displaySelection();
        });
        panel.add(count, BorderLayout.NORTH);
        panel.add(new JScrollPane(orders), BorderLayout.CENTER);
        till.setBackground(INK);
        till.setForeground(Color.WHITE);
        till.addActionListener(e -> {
            if (authorized()) controller.navigateTo("pos");
        });
        panel.add(till, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel detailPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 17f));
        title.setForeground(INK);
        panel.add(title, BorderLayout.NORTH);
        details.setEditable(false);
        details.setLineWrap(true);
        details.setWrapStyleWord(true);
        details.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 14));
        details.setMargin(new Insets(14, 16, 14, 16));
        details.getAccessibleContext().setAccessibleName("Order details");
        panel.add(new JScrollPane(details), BorderLayout.CENTER);
        JPanel actions = new JPanel(new GridLayout(2, 2, 6, 6));
        actions.setOpaque(false);
        cancel.addActionListener(e -> cancelSelected());
        receipt.addActionListener(e -> {
            OrderView order = orders.getSelectedValue();
            if (authorized() && order != null && order.receiptNumber() > 0 && controller.checkAccess("receipts"))
                openReceipt.accept(order.receiptNumber());
        });
        kitchen.addActionListener(e -> {
            if (authorized()) controller.navigateTo("kitchen");
        });
        actions.add(cancel);
        actions.add(receipt);
        actions.add(kitchen);
        returns.addActionListener(e -> {
            OrderView order = orders.getSelectedValue();
            if (authorized() && order != null && order.status() == OrderStatus.COMPLETED
                    && controller.checkAccess("returns")) openReturns.accept(order.receiptNumber());
        });
        actions.add(returns);
        panel.add(actions, BorderLayout.SOUTH);
        return panel;
    }

    private boolean authorized() {
        if (controller.currentScreen() != Screen.ORDERS) return false;
        if (controller.checkAccess("orders")) return true;
        controller.refreshCurrentScreen();
        model.clear();
        return false;
    }

    public void displayRecords() {
        if (!authorized()) return;
        OrderView previous = orders.getSelectedValue();
        List<OrderView> records = source.get();
        boolean hasDraft = records.stream().anyMatch(order -> order.status() == OrderStatus.DRAFT);
        till.setText(hasDraft ? "Resume draft" : "New order");
        till.setEnabled(controller.checkAccess("pos"));
        String term = query.getText().strip().toLowerCase(Locale.ROOT);
        model.clear();
        int row = 0;
        for (OrderView order : records) {
            if (status.getSelectedIndex() > 0 && !order.status().name().equals(status.getSelectedItem())) continue;
            boolean match = term.isEmpty() || switch (field.getSelectedIndex()) {
                case 0 -> term.equals(String.valueOf(order.number()));
                case 1 -> order.receiptNumber() > 0 && term.equals(String.valueOf(order.receiptNumber()));
                default -> order.pickup().toLowerCase(Locale.ROOT).contains(term);
            };
            if (!match) continue;
            if (previous != null && previous.id() == order.id()) row = model.size();
            model.addElement(order);
        }
        count.setText(model.size() + " of " + records.size() + " orders");
        if (model.isEmpty()) displaySelection();
        else {
            orders.setSelectedIndex(row);
            orders.ensureIndexIsVisible(row);
        }
    }

    private void displaySelection() {
        OrderView order = orders.getSelectedValue();
        if (order != null && !authorized()) return;
        boolean draft = order != null && order.status() == OrderStatus.DRAFT;
        boolean inKitchen = order != null && switch (order.status()) {
            case PAID, PREPARING, READY -> true;
            default -> false;
        };
        cancel.setEnabled(draft && controller.checkAccess("pos"));
        receipt.setEnabled(order != null && order.receiptNumber() > 0 && controller.checkAccess("receipts"));
        kitchen.setEnabled(inKitchen && controller.checkAccess("kitchen"));
        returns.setEnabled(order != null && order.status() == OrderStatus.COMPLETED
                && controller.checkAccess("returns"));
        if (order == null) {
            title.setText("Order details");
            details.setText("No matching orders.");
            return;
        }
        title.setText("Order #" + order.number() + "    •    " + order.status());
        StringBuilder text = new StringBuilder(order.pickup()).append("   •   ").append(order.type());
        timestamp(text, "Created", order.created());
        timestamp(text, "Paid", order.paid());
        timestamp(text, "Completed", order.completed());
        if (order.receiptNumber() > 0) text.append("\nReceipt #").append(order.receiptNumber());
        text.append("\n");
        for (var line : order.lines()) {
            text.append("\n").append(line.quantity().toPlainString()).append(" × ").append(line.product())
                    .append("    ").append(POSScreen.money(line.subtotal())).append(" EGP");
            if (!line.notes().isBlank()) text.append("\n  Note: ").append(line.notes());
        }
        if (!order.notes().isBlank()) text.append("\nOrder note: ").append(order.notes());
        text.append("\n\nSubtotal   ").append(POSScreen.money(order.subtotal()))
                .append("\nDiscount   ").append(POSScreen.money(order.discount()))
                .append("\nTax        ").append(POSScreen.money(order.tax()))
                .append("\nTotal      ").append(POSScreen.money(order.total())).append(" EGP");
        if (order.refunded().signum() > 0)
            text.append("\nRefunded   ").append(POSScreen.money(order.refunded())).append(" EGP");
        if (order.status() == OrderStatus.CANCELLED) text.append("\n\nCancelled before payment. No charge.");
        else if (draft) text.append("\n\nUnpaid. Resume the basket to edit or pay.");
        details.setText(text.toString());
        details.setCaretPosition(0);
    }

    private static void timestamp(StringBuilder text, String label, LocalDateTime time) {
        if (time != null) text.append("\n").append(label).append("   ").append(DATE.format(time));
    }

    private void cancelSelected() {
        OrderView order = orders.getSelectedValue();
        if (!authorized() || order == null || order.status() != OrderStatus.DRAFT) return;
        if (JOptionPane.showConfirmDialog(this, "Cancel unpaid order #" + order.number()
                + " and clear its basket?", "Cancel draft", JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
        if (!authorized() || !controller.checkAccess("pos")) return;
        try {
            cancelDraft.accept(order.id());
            displayRecords();
        } catch (IllegalStateException | SecurityException stale) {
            displayRecords();
            controller.showError("The basket or your access changed. Review the current order.");
        }
    }
}
