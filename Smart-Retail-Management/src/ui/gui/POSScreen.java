package ui.gui;

import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import order.Order;
import order.OrderItem;
import product.Product;
import ui.console.DemoShop;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** An in-memory training till. All financial and stock operations go through the shop. */
public final class POSScreen extends JPanel {
    private static final Color GREEN = new Color(24, 55, 49);
    private final DemoShop shop;
    private final ScreenController controller;
    private final CustomerManager customers;
    private final JComboBox<Customer> customer = new JComboBox<>();
    private boolean loadingCustomers;
    private final JTextField search = new JTextField();
    private final JComboBox<String> categories = new JComboBox<>();
    private final List<String> categoryIds = new ArrayList<>();
    private final JPanel products = new JPanel(new GridLayout(0, 1, 0, 8));
    private final DefaultTableModel lines = new DefaultTableModel(new String[]{"Item", "Qty", "EGP"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable cart = new JTable(lines);
    private final JLabel detail = new JLabel(" ");
    private final JLabel totals = new JLabel();
    private final JLabel total = new JLabel();
    private final JButton offer = new JButton();
    private final JButton pay = new JButton("Checkout");
    private final JButton last = new JButton("Last receipt");
    private Order currentOrder;
    private boolean busy;

    POSScreen(DemoShop shop, CustomerManager customers, ScreenController controller) {
        super(new GridLayout(1, 2, 16, 0));
        this.shop = shop;
        this.controller = controller;
        this.customers = customers;
        currentOrder = shop.draft(Customer.guest(""));
        setOpaque(false);
        add(menuPanel());
        add(cartPanel());
    }

    private static JPanel section() {
        JPanel panel = new JPanel(new BorderLayout(0, 12));
        panel.setBackground(Color.WHITE);
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        return panel;
    }

    private JPanel menuPanel() {
        JPanel panel = section();
        JPanel filters = new JPanel(new GridLayout(0, 1, 0, 6));
        filters.setOpaque(false);
        filters.add(new JLabel("Find a product by name or SKU"));
        filters.add(search);
        filters.add(categories);
        search.getAccessibleContext().setAccessibleName("Find product");
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { displayMenu(); }
            public void removeUpdate(DocumentEvent e) { displayMenu(); }
            public void changedUpdate(DocumentEvent e) { displayMenu(); }
        });
        categories.addActionListener(e -> displayMenu());
        panel.add(filters, BorderLayout.NORTH);
        JPanel list = new JPanel(new BorderLayout());
        list.setBackground(Color.WHITE);
        products.setOpaque(false);
        list.add(products, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(null);
        scroll.setPreferredSize(new Dimension(300, 240));
        panel.add(scroll, BorderLayout.CENTER);
        panel.add(new JLabel("Takeaway   •   Simulated payments only"), BorderLayout.SOUTH);
        return panel;
    }

    private JPanel cartPanel() {
        JPanel panel = section();
        customer.getAccessibleContext().setAccessibleName("Order customer");
        customer.setRenderer((list, value, index, selected, focus) -> {
            String text = value == null || value.isGuest() ? "Guest"
                    : value.getFullName() + "  •  #" + value.getCustomerId();
            return new DefaultListCellRenderer().getListCellRendererComponent(list, text, index, selected, focus);
        });
        customer.addActionListener(e -> {
            if (!loadingCustomers && customer.getSelectedItem() instanceof Customer choice)
                runAction(() -> assignCustomer(choice));
        });
        JPanel buyer = new JPanel(new BorderLayout(6, 0));
        buyer.setOpaque(false);
        buyer.add(customer, BorderLayout.CENTER);
        JButton lookup = new JButton("Find customer");
        lookup.addActionListener(e -> controller.navigateTo("customers"));
        buyer.add(lookup, BorderLayout.EAST);
        panel.add(buyer, BorderLayout.NORTH);
        cart.setRowHeight(32);
        cart.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        cart.getTableHeader().setReorderingAllowed(false);
        cart.getColumnModel().getColumn(0).setPreferredWidth(200);
        cart.getColumnModel().getColumn(1).setMaxWidth(48);
        cart.getColumnModel().getColumn(2).setMaxWidth(90);
        cart.getSelectionModel().addListSelectionListener(e -> {
            int row = cart.getSelectedRow();
            List<OrderItem> items = currentOrder.getItems();
            detail.setText(row >= 0 && row < items.size() ? describe(items.get(row)) : " ");
            detail.setToolTipText("Line details: " + detail.getText());
        });
        detail.putClientProperty("html.disable", true);
        JScrollPane basket = new JScrollPane(cart);
        basket.setPreferredSize(new Dimension(300, 145));
        panel.add(basket, BorderLayout.CENTER);
        JPanel commands = new JPanel(new GridLayout(0, 1, 0, 6));
        commands.setOpaque(false);
        commands.add(detail);
        JPanel edit = new JPanel(new GridLayout(1, 3, 6, 0));
        edit.setOpaque(false);
        for (String text : List.of("−", "+", "Remove")) {
            JButton change = new JButton(text);
            change.addActionListener(e -> runAction(() -> editLine(text)));
            edit.add(change);
        }
        commands.add(edit);
        offer.addActionListener(e -> runAction(() -> {
            if (currentOrder.getDiscountPolicyId() == 0) shop.applyOffer(currentOrder);
            else shop.clearOffer(currentOrder);
            updateCart();
        }));
        commands.add(offer);
        commands.add(totals);
        total.setFont(total.getFont().deriveFont(Font.BOLD, 19f));
        total.setForeground(GREEN);
        commands.add(total);
        pay.setBackground(GREEN);
        pay.setForeground(Color.WHITE);
        pay.addActionListener(e -> openCheckout());
        commands.add(pay);
        JPanel other = new JPanel(new GridLayout(1, 2, 6, 0));
        other.setOpaque(false);
        JButton clear = new JButton("Clear basket");
        clear.addActionListener(e -> runAction(() -> {
            if (hasDraft() && JOptionPane.showConfirmDialog(this, "Discard this order?",
                    "Clear basket", JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                shop.cancelDraft(currentOrder);
                newDraft();
            }
        }));
        last.addActionListener(e -> runAction(this::showReceipt));
        other.add(clear);
        other.add(last);
        commands.add(other);
        panel.add(commands, BorderLayout.SOUTH);
        return panel;
    }

    static String describe(OrderItem item) {
        String extras = item.getOptions().stream().map(o -> o.getOption().getName())
                .collect(Collectors.joining(", "));
        return (extras + " " + item.getSpecialInstructions()).strip();
    }

    private void editLine(String command) {
        int row = cart.getSelectedRow();
        if (row < 0) throw new IllegalArgumentException("Select a basket line first.");
        OrderItem item = currentOrder.getItems().get(row);
        if (command.equals("Remove")) currentOrder.removeItem(item.getLineId());
        else currentOrder.updateQuantity(item.getLineId(),
                item.getQuantity().add(BigDecimal.valueOf(command.equals("+") ? 1 : -1)));
        updateCart();
    }

    private void assignCustomer(Customer choice) {
        if (!choice.isGuest() && !choice.getActive()) throw new IllegalArgumentException("Customer inactive.");
        // Reopening the POS with the same customer must not invalidate an approved discount.
        if (currentOrder.getCustomerId() != choice.getCustomerId())
            currentOrder.setCustomerId(choice.getCustomerId());
        if (!currentOrder.getPickupName().equals(choice.getFullName()))
            currentOrder.setCustomerName(choice.getFullName());
        updateCart();
    }

    void selectCustomer(int id) {
        if (controller.currentScreen() != ScreenController.Screen.CUSTOMERS
                || !controller.checkAccess("customers") || !controller.checkAccess("pos")) return;
        assignCustomer(id == 0 ? Customer.guest("") : customers.findById(id));
        controller.navigateTo("pos");
    }

    private void refreshCustomers() {
        loadingCustomers = true;
        try {
            customer.removeAllItems();
            customer.addItem(Customer.guest(""));
            for (Customer active : customers.searchActive("")) {
                customer.addItem(active);
                if (active.getCustomerId() == currentOrder.getCustomerId()) customer.setSelectedItem(active);
            }
        } finally {
            loadingCustomers = false;
        }
        if (customer.getSelectedIndex() == 0 && currentOrder.getCustomerId() != 0)
            controller.showError("Customer inactive. The basket has been returned to Guest.");
        assignCustomer((Customer) customer.getSelectedItem());
    }

    void refresh() {
        refreshCustomers();
        int selected = categories.getSelectedIndex();
        categoryIds.clear();
        categories.removeAllItems();
        categoryIds.add("");
        categories.addItem("All categories");
        for (var category : shop.menu().getAvailableCategories()) {
            categoryIds.add(category.getCategoryId());
            categories.addItem(category.getName());
        }
        categories.setSelectedIndex(selected > 0 && selected < categoryIds.size() ? selected : 0);
        displayMenu();
        updateCart();
    }

    public void displayMenu() {
        int index = categories.getSelectedIndex();
        if (index < 0 || index >= categoryIds.size()) return;
        products.removeAll();
        for (Product product : shop.menu().searchMenu(search.getText())) {
            if (index > 0 && !product.getCategoryId().equals(categoryIds.get(index))) continue;
            String id = product.getProductId();
            boolean available = shop.menu().isProductAvailable(id);
            JButton tile = new JButton(product.getName() + "    •    " +
                    (available ? money(product.getBasePrice()) + " EGP" : "Sold out"));
            tile.setBackground(new Color(241, 236, 223));
            tile.setForeground(GREEN);
            tile.setFont(tile.getFont().deriveFont(Font.BOLD, 16f));
            tile.setHorizontalAlignment(SwingConstants.LEFT);
            tile.setBorder(new EmptyBorder(20, 16, 20, 16));
            tile.setEnabled(available);
            tile.addActionListener(e -> selectProduct(id));
            products.add(tile);
        }
        if (products.getComponentCount() == 0) products.add(new JLabel("No matching products"));
        products.revalidate();
        products.repaint();
    }

    public void selectProduct(String id) {
        runAction(() -> {
            Product product = shop.menu().getAvailableProducts().stream()
                    .filter(p -> p.getProductId().equals(id)).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Unknown product."));
            if (!shop.menu().isProductAvailable(id)) throw new IllegalStateException("Sold out.");
            new CustomizationDialog(this, product, (quantity, notes, variant, options) -> {
                shop.addLine(currentOrder, id, quantity, notes, variant, options);
                cart.clearSelection();
            }).setVisible(true);
            updateCart();
        });
    }

    public void updateCart() {
        int selected = cart.getSelectedRow();
        lines.setRowCount(0);
        for (OrderItem item : currentOrder.getItems()) {
            String size = item.getSelectedVariant() == null ? "" : " • " + item.getSelectedVariant().getSizeName();
            lines.addRow(new Object[]{item.getProduct().getName() + size, item.getQuantity(),
                    money(item.calculateSubtotal())});
        }
        if (hasDraft()) {
            int row = selected < 0 ? lines.getRowCount() - 1 : Math.min(selected, lines.getRowCount() - 1);
            cart.setRowSelectionInterval(row, row);
        }
        offer.setEnabled(hasDraft());
        offer.setText(currentOrder.getDiscountPolicyId() == 0 ? "Simulate 10% approval" : "Remove discount");
        last.setEnabled(shop.hasReceipts());
        pay.setEnabled(hasDraft() && !busy);
        displayTotal();
    }

    static String money(BigDecimal amount) { return amount.setScale(2).toPlainString(); }

    public void displayTotal() {
        totals.setText("Subtotal " + money(currentOrder.calculateSubtotal()) + "   Discount "
                + money(currentOrder.calculateDiscount()) + "   Tax " + money(currentOrder.calculateTax()));
        total.setText("Total   " + money(currentOrder.calculateTotal()) + " EGP");
    }

    public void openCheckout() {
        runAction(() -> {
            shop.check(currentOrder);
            pay.setEnabled(false);
            try {
                CheckoutDialog dialog = new CheckoutDialog(this, currentOrder, method -> {
                    if (controller.currentScreen() != ScreenController.Screen.POS || !controller.checkAccess("pos"))
                        throw new SecurityException("Return to an authorized till to check out.");
                    return shop.pay(currentOrder, method);
                });
                dialog.setVisible(true);
                if (dialog.receipt() != null) {
                    newDraft();
                    showReceipt();
                }
            } finally {
                pay.setEnabled(hasDraft());
            }
        });
    }

    private void newDraft() {
        currentOrder = shop.draft(Customer.guest(""));
        customer.setSelectedIndex(0);
        updateCart();
        displayMenu();
    }

    private void showReceipt() {
        controller.navigateTo("receipts");
    }

    boolean hasDraft() { return !currentOrder.getItems().isEmpty(); }

    List<DemoShop.OrderView> orderHistory() {
        return shop.orderHistory(currentOrder);
    }

    void cancelDraft(int orderId) {
        if (controller.currentScreen() != ScreenController.Screen.ORDERS || !controller.checkAccess("orders")
                || !controller.checkAccess("pos")) throw new SecurityException("Order access required.");
        if (busy || !hasDraft() || currentOrder.getOrderId() != orderId)
            throw new IllegalStateException("The active basket has changed.");
        shop.cancelDraft(currentOrder);
        newDraft();
    }

    private void runAction(Runnable action) {
        if (busy || controller.currentScreen() != ScreenController.Screen.POS || !controller.checkAccess("pos")) return;
        busy = true;
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException | ArithmeticException | SecurityException failure) {
            controller.showError(failure.getMessage());
        } finally {
            busy = false;
            pay.setEnabled(hasDraft());
        }
    }
}
