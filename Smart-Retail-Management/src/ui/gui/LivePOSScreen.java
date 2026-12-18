package ui.gui;

import business_errors.BusinessException;
import kitchen.KitchenService.PreparationTicket;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import payment.PaymentMethod;
import product.Product;
import receipt.Receipt;
import store.Cart;
import store.LiveStore;
import store.StaffSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** The till for a saved store. Every sale is priced, paid and saved by {@link LiveStore}. */
final class LivePOSScreen extends JPanel {
    private static final Color GREEN = new Color(24, 55, 49);
    private final LiveStore store;
    private final Supplier<StaffSession> session;
    private final ScreenController controller;
    private final Cart cart = new Cart();
    private final JTextField search = new JTextField();
    private final JComboBox<String> categories = new JComboBox<>();
    private final List<String> categoryIds = new ArrayList<>();
    private final JPanel products = new JPanel(new GridLayout(0, 1, 0, 8));
    private final DefaultTableModel lines = new DefaultTableModel(new String[]{"Item", "Qty", "Amount"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable basket = new JTable(lines);
    private final JTextField pickup = new JTextField();
    private final JLabel totals = new JLabel(" ");
    private final JLabel total = new JLabel(" ");
    private final JButton pay = new JButton("Checkout");
    private final JButton last = new JButton("Last receipt");
    private final DefaultListModel<PreparationTicket> ready = new DefaultListModel<>();
    private final JList<PreparationTicket> pickups = new JList<>(ready);
    private LiveStore.Catalog catalog;
    private Order preview;
    private Receipt lastReceipt;
    private boolean busy;
    // Tests replace the modal receipt window.
    Consumer<Receipt> receiptViewer = this::showReceiptWindow;

    LivePOSScreen(LiveStore store, Supplier<StaffSession> session, ScreenController controller) {
        super(new GridLayout(1, 2, 16, 0));
        this.store = store;
        this.session = session;
        this.controller = controller;
        setOpaque(false);
        add(menuPanel());
        add(basketPanel());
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
        scroll.setPreferredSize(new Dimension(300, 200));
        panel.add(scroll, BorderLayout.CENTER);

        JPanel handover = new JPanel(new BorderLayout(0, 6));
        handover.setOpaque(false);
        handover.add(new JLabel("Ready for pickup"), BorderLayout.NORTH);
        pickups.setVisibleRowCount(3);
        pickups.setCellRenderer((list1, ticket, index, selected, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list1, "Order #" + ticket.orderNumber() + "   " + ticket.pickupName(),
                        index, selected, focus));
        handover.add(new JScrollPane(pickups), BorderLayout.CENTER);
        JButton handed = new JButton("Mark handed over");
        handed.addActionListener(e -> runAction(this::handOver));
        handover.add(handed, BorderLayout.SOUTH);
        panel.add(handover, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel basketPanel() {
        JPanel panel = section();
        JPanel name = new JPanel(new BorderLayout(8, 0));
        name.setOpaque(false);
        name.add(new JLabel("Pickup name"), BorderLayout.WEST);
        pickup.getAccessibleContext().setAccessibleName("Pickup name");
        name.add(pickup, BorderLayout.CENTER);
        panel.add(name, BorderLayout.NORTH);
        basket.setRowHeight(32);
        basket.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        basket.getTableHeader().setReorderingAllowed(false);
        basket.getColumnModel().getColumn(0).setPreferredWidth(200);
        basket.getColumnModel().getColumn(1).setMaxWidth(48);
        basket.getColumnModel().getColumn(2).setMaxWidth(110);
        JScrollPane scroll = new JScrollPane(basket);
        scroll.setPreferredSize(new Dimension(300, 160));
        panel.add(scroll, BorderLayout.CENTER);
        JPanel commands = new JPanel(new GridLayout(0, 1, 0, 6));
        commands.setOpaque(false);
        JPanel edit = new JPanel(new GridLayout(1, 3, 6, 0));
        edit.setOpaque(false);
        for (String text : List.of("−", "+", "Remove")) {
            JButton change = new JButton(text);
            change.addActionListener(e -> runAction(() -> editLine(text)));
            edit.add(change);
        }
        commands.add(edit);
        commands.add(totals);
        total.setFont(total.getFont().deriveFont(Font.BOLD, 19f));
        total.setForeground(GREEN);
        commands.add(total);
        pay.setBackground(GREEN);
        pay.setForeground(Color.WHITE);
        pay.addActionListener(e -> runAction(this::openCheckout));
        commands.add(pay);
        JPanel other = new JPanel(new GridLayout(1, 2, 6, 0));
        other.setOpaque(false);
        JButton clear = new JButton("Clear basket");
        clear.addActionListener(e -> runAction(() -> {
            if (hasDraft() && JOptionPane.showConfirmDialog(this, "Discard this basket?", "Clear basket",
                    JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                cart.clear();
                pickup.setText("");
                updateBasket();
            }
        }));
        last.addActionListener(e -> runAction(() -> receiptViewer.accept(lastReceipt)));
        other.add(clear);
        other.add(last);
        commands.add(other);
        panel.add(commands, BorderLayout.SOUTH);
        return panel;
    }

    boolean hasDraft() { return !cart.isEmpty(); }

    /** Reloads the menu, stock and pickups from the saved store. */
    void refresh() {
        if (!allowed()) return;
        try {
            catalog = store.catalog(session.get());
        } catch (RuntimeException failure) {
            catalog = null;
            controller.showError(message(failure));
        }
        int selected = categories.getSelectedIndex();
        categoryIds.clear();
        categories.removeAllItems();
        categoryIds.add("");
        categories.addItem("All categories");
        if (catalog != null) {
            for (var category : catalog.menu().getAvailableCategories()) {
                categoryIds.add(category.getCategoryId());
                categories.addItem(category.getName());
            }
        }
        categories.setSelectedIndex(selected > 0 && selected < categoryIds.size() ? selected : 0);
        displayMenu();
        updateBasket();
        refreshPickups();
    }

    private void displayMenu() {
        int index = categories.getSelectedIndex();
        if (index < 0 || index >= categoryIds.size()) return;
        products.removeAll();
        if (catalog != null) {
            for (Product product : catalog.menu().searchMenu(search.getText())) {
                if (index > 0 && !product.getCategoryId().equals(categoryIds.get(index))) continue;
                String id = product.getProductId();
                boolean available = catalog.menu().isProductAvailable(id);
                JButton tile = new JButton(product.getName() + "    •    "
                        + (available ? POSScreen.money(product.getBasePrice()) + " " + catalog.currency() : "Sold out"));
                tile.setName("product-" + id);
                tile.setBackground(new Color(241, 236, 223));
                tile.setForeground(GREEN);
                tile.setFont(tile.getFont().deriveFont(Font.BOLD, 16f));
                tile.setHorizontalAlignment(SwingConstants.LEFT);
                tile.setBorder(new EmptyBorder(20, 16, 20, 16));
                tile.setEnabled(available);
                tile.addActionListener(e -> runAction(() -> selectProduct(product)));
                products.add(tile);
            }
        }
        if (products.getComponentCount() == 0) {
            products.add(new JLabel(catalog == null || catalog.menu().getAvailableProducts().isEmpty()
                    ? "The menu is empty. A manager must add products first." : "No matching products"));
        }
        products.revalidate();
        products.repaint();
    }

    private void selectProduct(Product product) {
        new CustomizationDialog(this, product, catalog.currency(), (quantity, notes, variant, options) -> {
            Map<String, Integer> extras = new LinkedHashMap<>();
            for (var option : options) extras.put(option.getOption().getOptionId(), option.getQuantity());
            addLine(new Cart.Line(product.getProductId(), variant == null ? null : variant.getVariantId(),
                    extras, quantity, notes));
        }).setVisible(true);
    }

    /** Adds a line only if the basket can still be priced and filled from stock. */
    void addLine(Cart.Line line) {
        cart.add(line);
        try {
            updateBasket();
        } catch (RuntimeException refused) {
            cart.remove(cart.lines().size() - 1);
            updateBasket();
            throw refused;
        }
        basket.setRowSelectionInterval(lines.getRowCount() - 1, lines.getRowCount() - 1);
    }

    private void editLine(String command) {
        int row = basket.getSelectedRow();
        if (row < 0) throw new IllegalArgumentException("Select a basket line first.");
        Cart.Line before = cart.lines().get(row);
        if (command.equals("Remove")) cart.remove(row);
        else cart.setQuantity(row, before.quantity() + (command.equals("+") ? 1 : -1));
        try {
            updateBasket();
        } catch (RuntimeException refused) {
            cart.setQuantity(row, before.quantity());
            updateBasket();
            throw refused;
        }
        if (row < lines.getRowCount()) basket.setRowSelectionInterval(row, row);
    }

    private void updateBasket() {
        cart.setPickupName(pickup.getText());
        preview = cart.isEmpty() ? null : store.preview(session.get(), cart);
        lines.setRowCount(0);
        if (preview != null) {
            for (OrderItem item : preview.getItems()) {
                String size = item.getSelectedVariant() == null ? "" : " • " + item.getSelectedVariant().getSizeName();
                String extras = POSScreen.describe(item);
                lines.addRow(new Object[]{item.getProduct().getName() + size + (extras.isEmpty() ? "" : " (" + extras + ")"),
                        item.getQuantity(), POSScreen.money(item.calculateSubtotal())});
            }
        }
        String currency = catalog == null ? "" : " " + catalog.currency();
        totals.setText(preview == null ? "Basket empty" : "Subtotal " + POSScreen.money(preview.calculateSubtotal())
                + "   Tax " + POSScreen.money(preview.calculateTax()));
        total.setText("Total   " + (preview == null ? "0.00" : POSScreen.money(preview.calculateTotal())) + currency);
        pay.setEnabled(preview != null && !busy);
        last.setEnabled(lastReceipt != null);
    }

    private void openCheckout() {
        updateBasket();
        if (preview == null) throw new IllegalStateException("Add at least one item first.");
        CheckoutDialog dialog = new CheckoutDialog(this, preview, this::checkout, catalog.currency(), true);
        dialog.setVisible(true);
    }

    /** Charges the basket. Used by the checkout window and by tests. */
    Receipt checkout(PaymentMethod method) {
        if (!allowed()) throw new SecurityException("Sign in at an authorized till to check out.");
        cart.setPickupName(pickup.getText());
        Receipt receipt;
        try {
            receipt = store.checkout(session.get(), cart, method);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not save the sale. Nothing was recorded; check the data folder.");
        }
        lastReceipt = receipt;
        cart.clear();
        pickup.setText("");
        SwingUtilities.invokeLater(() -> {
            refresh();
            receiptViewer.accept(receipt);
        });
        return receipt;
    }

    private void showReceiptWindow(Receipt receipt) {
        if (receipt == null) return;
        JTextArea text = new JTextArea(receipt.formatReceipt(), 24, 40);
        text.setEditable(false);
        text.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        JOptionPane.showMessageDialog(this, new JScrollPane(text), "Receipt " + receipt.getReceiptNumber(),
                JOptionPane.PLAIN_MESSAGE);
    }

    private void refreshPickups() {
        ready.clear();
        try {
            for (PreparationTicket ticket : store.kitchenBoard(session.get()))
                if (ticket.status() == OrderStatus.READY) ready.addElement(ticket);
        } catch (RuntimeException failure) {
            controller.showError(message(failure));
        }
    }

    private void handOver() {
        PreparationTicket ticket = pickups.getSelectedValue();
        if (ticket == null) throw new IllegalArgumentException("Select a ready order first.");
        try {
            store.advanceTicket(session.get(), ticket.ticketId(), OrderStatus.READY);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        refreshPickups();
    }

    DefaultListModel<PreparationTicket> readyOrders() { return ready; }

    private boolean allowed() {
        return controller.currentScreen() == ScreenController.Screen.POS && controller.checkAccess("pos");
    }

    private void runAction(Runnable action) {
        if (busy || !allowed()) return;
        busy = true;
        try {
            action.run();
        } catch (RuntimeException failure) {
            controller.showError(message(failure));
        } finally {
            busy = false;
            pay.setEnabled(preview != null);
        }
    }

    static String message(RuntimeException failure) {
        if (failure instanceof UncheckedIOException) return "Could not save. Check the data folder and try again.";
        if (failure instanceof BusinessException || failure instanceof IllegalArgumentException
                || failure instanceof IllegalStateException || failure instanceof SecurityException
                || failure instanceof ArithmeticException) return failure.getMessage();
        return "Unable to complete that action. Please retry.";
    }
}
