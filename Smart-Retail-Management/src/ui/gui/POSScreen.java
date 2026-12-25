package ui.gui;

import business_errors.BusinessException;
import kitchen.KitchenService.PreparationTicket;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.SelectedOption;
import payment.PaymentMethod;
import product.Category;
import product.Product;
import receipt.Receipt;
import store.Accounts;
import store.Cart;
import store.LiveStore;

import java.awt.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * The till for a saved store. Every sale is priced, paid and saved by {@link LiveStore}.
 * A cashier opens their shift before selling, so cash in the drawer can be counted at the end.
 */
final class POSScreen extends JPanel {
    private static final Color GREEN = Theme.INK;
    private final LiveStore store;
    private final SessionSource session;
    private final ScreenController controller;
    private final Cart cart = new Cart();
    private final JTextField search = new JTextField();
    private final JComboBox<String> categories = new JComboBox<>();
    private final List<String> categoryIds = new ArrayList<>();
    private final JPanel products = new JPanel(new GridLayout(0, 2, 10, 10));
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
    private final JLabel shiftStatus = new JLabel(" ");
    private final Animations.PulsingDot shiftDot = new Animations.PulsingDot(Theme.WARNING);
    private final JButton openShift = new JButton("Open shift");
    private final JPanel banner = new JPanel(new BorderLayout(12, 0));
    private final JRadioButton takeaway = new JRadioButton("Takeaway", true);
    private final JRadioButton dineIn = new JRadioButton("Dine in");
    private final JSpinner table = new JSpinner(new SpinnerNumberModel(1, 1, 999, 1));
    private final JLabel customerLabel = new JLabel("Walk-in guest");
    private final JButton clearCustomer = new JButton("Guest");
    private final JComboBox<Object> discount = new JComboBox<>();
    private final JSpinner points = new JSpinner(new SpinnerNumberModel(0, 0, 0, 10));
    private final JLabel pointsWorth = new JLabel(" ");
    private final JPanel pointsRow = new JPanel(new BorderLayout(8, 0));
    private final JLabel discountNote = new JLabel(" ");
    private LiveStore.CustomerView customer;
    private Accounts.ShiftView shift;
    private boolean syncing;
    private LiveStore.Catalog catalog;
    private Order preview;
    private Receipt lastReceipt;
    private boolean busy;
    // Tests replace the modal receipt window.
    ReceiptViewer receiptViewer = receipt -> showReceiptWindow(receipt);

    POSScreen(LiveStore store, SessionSource session, ScreenController controller) {
        super(new BorderLayout(0, 12));
        this.store = store;
        this.session = session;
        this.controller = controller;
        setOpaque(false);
        add(shiftBanner(), BorderLayout.NORTH);
        JPanel columns = new JPanel(new GridLayout(1, 2, 16, 0));
        columns.setOpaque(false);
        columns.add(menuPanel());
        columns.add(basketPanel());
        add(columns, BorderLayout.CENTER);
    }

    private JPanel shiftBanner() {
        banner.setBorder(Theme.cardBorder(Theme.BORDER, 10, 10, 16));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(shiftDot);
        shiftStatus.setFont(Theme.font(Font.BOLD, 13.5f));
        left.add(shiftStatus);
        banner.add(left, BorderLayout.CENTER);
        Theme.stylePrimaryButton(openShift);
        openShift.setIcon(Icons.of(Icons.Glyph.CLOCK, 15, Color.WHITE));
        openShift.setIconTextGap(7);
        Animations.installHoverFade(openShift, Theme.INK, Theme.INK_HOVER);
        openShift.addActionListener(e -> runAction(() -> {
            if (shift == null) askOpenShift();
            else controller.navigateTo("my_shift");
        }));
        banner.add(openShift, BorderLayout.EAST);
        return banner;
    }

    private static JPanel section() {
        return Theme.card(new BorderLayout(0, 12), 16, 18);
    }

    private JPanel menuPanel() {
        JPanel panel = section();
        JPanel filters = new JPanel(new GridLayout(0, 1, 0, 8));
        filters.setOpaque(false);
        filters.add(Theme.heading("Menu", 15.5f, Theme.INK));
        Theme.styleField(search);
        search.putClientProperty("JTextField.placeholderText", "Search by name or SKU...");
        search.getAccessibleContext().setAccessibleName("Find product");
        filters.add(search);
        filters.add(categories);
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { displayMenu(); }
            public void removeUpdate(DocumentEvent e) { displayMenu(); }
            public void changedUpdate(DocumentEvent e) { displayMenu(); }
        });
        categories.addActionListener(e -> displayMenu());
        panel.add(filters, BorderLayout.NORTH);
        JPanel list = new JPanel(new BorderLayout());
        list.setOpaque(false);
        products.setOpaque(false);
        products.setBorder(new EmptyBorder(4, 0, 4, 4));
        list.add(products, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(list);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.setPreferredSize(new Dimension(320, 220));
        panel.add(scroll, BorderLayout.CENTER);

        JPanel handover = new JPanel(new BorderLayout(0, 6));
        handover.setOpaque(false);
        handover.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                new EmptyBorder(10, 0, 0, 0)));
        handover.add(Theme.heading("Ready for pickup", 13.5f, Theme.INK), BorderLayout.NORTH);
        pickups.setVisibleRowCount(3);
        pickups.setFixedCellHeight(30);
        pickups.setFont(Theme.font(Font.PLAIN, 13f));
        pickups.setCellRenderer((component, ticket, index, selected, focus) -> {
            String text = "Order #" + ticket.getOrderNumber() + "   ·   " + ticket.getPickupName();
            JLabel row = (JLabel) new DefaultListCellRenderer()
                    .getListCellRendererComponent(component, text, index, selected, false);
            row.setBorder(new EmptyBorder(0, 10, 0, 10));
            return row;
        });
        handover.add(Theme.styleScroll(new JScrollPane(pickups)), BorderLayout.CENTER);
        JButton handed = Theme.secondaryButton("Mark handed over");
        handed.setIcon(Icons.of(Icons.Glyph.ARROW_RIGHT, 15, Theme.INK));
        handed.setIconTextGap(7);
        handed.addActionListener(e -> runAction(() -> handOver()));
        handover.add(handed, BorderLayout.SOUTH);
        panel.add(handover, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel basketPanel() {
        JPanel panel = section();
        panel.add(orderDetails(), BorderLayout.NORTH);
        Theme.styleTable(basket);
        basket.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        basket.getColumnModel().getColumn(0).setPreferredWidth(200);
        basket.getColumnModel().getColumn(1).setMaxWidth(52);
        basket.getColumnModel().getColumn(2).setMaxWidth(115);
        JScrollPane scroll = Theme.styleScroll(new JScrollPane(basket));
        scroll.setPreferredSize(new Dimension(320, 160));
        panel.add(scroll, BorderLayout.CENTER);
        JPanel commands = new JPanel(new GridLayout(0, 1, 0, 8));
        commands.setOpaque(false);
        JPanel edit = new JPanel(new GridLayout(1, 3, 6, 0));
        edit.setOpaque(false);
        for (String text : List.of("−", "+", "Remove")) {
            JButton change = new JButton(text);
            if ("Remove".equals(text)) {
                Theme.styleDangerButton(change);
                change.setIcon(Icons.of(Icons.Glyph.TRASH, 14, Theme.DANGER));
                change.setIconTextGap(6);
            } else {
                Theme.styleSecondaryButton(change);
                change.setIcon(Icons.of("+".equals(text) ? Icons.Glyph.PLUS : Icons.Glyph.MINUS, 14, Theme.INK));
                change.setText("");
                change.setToolTipText("+".equals(text) ? "Increase quantity" : "Decrease quantity");
            }
            change.addActionListener(e -> runAction(() -> editLine(text)));
            edit.add(change);
        }
        commands.add(edit);

        JPanel totalBox = Theme.tintedCard(new BorderLayout(0, 2), Theme.SURFACE_ALT, Theme.BORDER, 10, 10, 14);
        totals.setFont(Theme.font(Font.PLAIN, 12.5f));
        totals.setForeground(Theme.MUTED);
        total.setFont(Theme.font(Font.BOLD, 20f));
        total.setForeground(GREEN);
        totalBox.add(totals, BorderLayout.NORTH);
        totalBox.add(total, BorderLayout.CENTER);
        commands.add(totalBox);

        Theme.stylePrimaryButton(pay);
        pay.setIcon(Icons.of(Icons.Glyph.CHECK, 17, Color.WHITE));
        pay.setIconTextGap(8);
        pay.setFont(Theme.font(Font.BOLD, 15f));
        pay.setBorder(new EmptyBorder(12, 16, 12, 16));
        Animations.installHoverFade(pay, Theme.INK, Theme.INK_HOVER);
        pay.addActionListener(e -> runAction(() -> openCheckout()));
        commands.add(pay);

        JPanel other = new JPanel(new GridLayout(1, 2, 6, 0));
        other.setOpaque(false);
        JButton clear = Theme.secondaryButton("Clear basket");
        clear.setIcon(Icons.of(Icons.Glyph.TRASH, 14, Theme.MUTED));
        clear.setIconTextGap(6);
        clear.addActionListener(e -> runAction(() -> {
            if (hasDraft() && JOptionPane.showConfirmDialog(this, "Discard this basket?", "Clear basket",
                    JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION) {
                cart.clear();
                customer = null;
                pickup.setText("");
                syncControls();
                updateBasket();
            }
        }));
        Theme.styleSecondaryButton(last);
        last.setIcon(Icons.of(Icons.Glyph.RECEIPT, 14, Theme.INK));
        last.setIconTextGap(6);
        last.addActionListener(e -> runAction(() -> receiptViewer.showReceipt(lastReceipt)));
        other.add(clear);
        other.add(last);
        commands.add(other);
        panel.add(commands, BorderLayout.SOUTH);
        return panel;
    }

    private static JPanel row(String label, JComponent... parts) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        JLabel caption = new JLabel(label);
        caption.setPreferredSize(new Dimension(92, caption.getPreferredSize().height));
        row.add(caption, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        right.setOpaque(false);
        for (JComponent part : parts) right.add(part);
        if (parts.length == 1 && !(parts[0] instanceof AbstractButton)) row.add(parts[0], BorderLayout.CENTER);
        else row.add(right, BorderLayout.CENTER);
        return row;
    }

    /** Pickup name, takeaway or dine-in, the customer for points, and one discount. */
    private JPanel orderDetails() {
        JPanel details = new JPanel(new GridLayout(0, 1, 0, 6));
        details.setOpaque(false);
        pickup.getAccessibleContext().setAccessibleName("Pickup name");
        details.add(row("Pickup name", pickup));

        ButtonGroup kind = new ButtonGroup();
        kind.add(takeaway);
        kind.add(dineIn);
        takeaway.setOpaque(false);
        dineIn.setOpaque(false);
        table.getAccessibleContext().setAccessibleName("Table number");
        table.setEnabled(false);
        takeaway.addActionListener(e -> change(() -> setOrderType(false)));
        dineIn.addActionListener(e -> change(() -> setOrderType(true)));
        table.addChangeListener(e -> change(() -> cart.setTableNumber((Integer) table.getValue())));
        details.add(row("Order", takeaway, dineIn, new JLabel("Table"), table));

        JButton find = new JButton("Find or add");
        find.addActionListener(e -> runAction(() -> askCustomer()));
        clearCustomer.setToolTipText("Sell to a walk-in guest instead");
        clearCustomer.addActionListener(e -> change(() -> useCustomer(null)));
        JPanel customerRow = row("Customer", customerLabel);
        JPanel customerButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        customerButtons.setOpaque(false);
        customerButtons.add(find);
        customerButtons.add(clearCustomer);
        customerRow.add(customerButtons, BorderLayout.EAST);
        details.add(customerRow);

        discount.getAccessibleContext().setAccessibleName("Discount");
        discount.addActionListener(e -> change(() -> {
            Object picked = discount.getSelectedItem();
            cart.setDiscountPolicyId(picked instanceof LiveStore.DiscountView ? ((LiveStore.DiscountView) picked).getPolicyId() : 0);
            if (cart.getDiscountPolicyId() > 0) cart.setPointsToRedeem(0);
        }));
        details.add(row("Discount", discount));

        points.getAccessibleContext().setAccessibleName("Points to use");
        ((JSpinner.DefaultEditor) points.getEditor()).getTextField().setColumns(6);
        points.addChangeListener(e -> change(() -> {
            cart.setPointsToRedeem((Integer) points.getValue());
            if (cart.getPointsToRedeem() > 0) cart.setDiscountPolicyId(0);
        }));
        pointsRow.setOpaque(false);
        JLabel caption = new JLabel("Use points");
        caption.setPreferredSize(new Dimension(92, caption.getPreferredSize().height));
        pointsRow.add(caption, BorderLayout.WEST);
        JPanel spend = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        spend.setOpaque(false);
        spend.add(points);
        spend.add(pointsWorth);
        pointsRow.add(spend, BorderLayout.CENTER);
        pointsRow.setVisible(false);
        details.add(pointsRow);
        discountNote.setForeground(new Color(140, 90, 20));
        details.add(discountNote);
        return details;
    }

    /**
     * Applies a change to the order details and reprices the basket. A change the store
     * refuses (for example more points than the order is worth) is undone.
     */
    private void change(Runnable apply) {
        if (syncing) return;
        runAction(() -> applyChange(apply));
    }

    private void applyChange(Runnable apply) {
        OrderType type = cart.getOrderType();
        int tableNumber = cart.getTableNumber();
        int customerId = cart.getCustomerId();
        LiveStore.CustomerView person = customer;
        int policy = cart.getDiscountPolicyId();
        int spent = cart.getPointsToRedeem();
        try {
            apply.run();
            updateBasket();
        } catch (RuntimeException refused) {
            cart.setOrderType(type);
            cart.setTableNumber(tableNumber);
            cart.setCustomerId(customerId);
            customer = person;
            cart.setDiscountPolicyId(policy);
            cart.setPointsToRedeem(spent);
            updateBasket();
            throw refused;
        } finally {
            syncControls();
        }
    }

    private void setOrderType(boolean eatIn) {
        cart.setOrderType(eatIn ? OrderType.DINE_IN : OrderType.TAKEAWAY);
        if (eatIn) cart.setTableNumber((Integer) table.getValue());
    }

    /** Shows the cart's order details in the controls without firing their listeners. */
    private void syncControls() {
        syncing = true;
        try {
            boolean eatIn = cart.getOrderType() == OrderType.DINE_IN;
            dineIn.setSelected(eatIn);
            takeaway.setSelected(!eatIn);
            table.setEnabled(eatIn);
            if (eatIn && cart.getTableNumber() > 0) table.setValue(cart.getTableNumber());
            customerLabel.setText(customer == null ? "Walk-in guest"
                    : customer.getFullName() + (customer.isMember() ? " | " + customer.getPoints() + " pts" : " | not in loyalty"));
            clearCustomer.setVisible(customer != null);
            discount.removeAllItems();
            discount.addItem("No discount");
            if (catalog != null) for (LiveStore.DiscountView view : catalog.getDiscounts()) discount.addItem(view);
            discount.setSelectedIndex(0);
            for (int i = 1; i < discount.getItemCount(); i++)
                if (((LiveStore.DiscountView) discount.getItemAt(i)).getPolicyId() == cart.getDiscountPolicyId())
                    discount.setSelectedIndex(i);
            boolean canSpend = customer != null && customer.isMember() && customer.getPoints() > 0
                    && catalog != null && catalog.getPointValue() != null;
            pointsRow.setVisible(canSpend);
            if (canSpend) {
                points.setModel(new SpinnerNumberModel(Math.min(cart.getPointsToRedeem(), customer.getPoints()),
                        0, customer.getPoints(), 10));
                ((JSpinner.DefaultEditor) points.getEditor()).getTextField().setColumns(6);
                pointsWorth.setText("of " + customer.getPoints() + ", worth "
                        + Money.money(catalog.getPointValue().multiply(BigDecimal.valueOf(customer.getPoints())))
                        + " " + catalog.getCurrency());
            }
        } finally {
            syncing = false;
        }
        revalidate();
        repaint();
    }

    private void askCustomer() {
        CustomerDialog dialog = new CustomerDialog(this, store, session.get());
        dialog.setVisible(true);
        if (dialog.chosen() != null) applyChange(() -> useCustomer(dialog.chosen()));
    }

    /** Puts a registered customer on the order so it earns or spends their points; null for a guest. */
    void useCustomer(LiveStore.CustomerView chosen) {
        customer = chosen;
        cart.setCustomerId(chosen == null ? 0 : chosen.getId());
        if (chosen == null) cart.setPointsToRedeem(0);
    }

    /** Test hooks for the order details; each reprices the basket like the controls do. */
    void chooseCustomer(LiveStore.CustomerView chosen) { applyChange(() -> useCustomer(chosen)); }
    void chooseDineIn(int tableNumber) {
        applyChange(() -> { cart.setOrderType(OrderType.DINE_IN); cart.setTableNumber(tableNumber); });
    }
    void chooseDiscount(int policyId) {
        applyChange(() -> { cart.setDiscountPolicyId(policyId); if (policyId > 0) cart.setPointsToRedeem(0); });
    }
    void choosePoints(int count) {
        applyChange(() -> { cart.setPointsToRedeem(count); if (count > 0) cart.setDiscountPolicyId(0); });
    }
    String totalsText() { return totals.getText(); }
    String shiftText() { return shiftStatus.getText(); }
    boolean pointsShown() { return pointsRow.isVisible(); }

    private void askOpenShift() {
        JTextField drawer = new JTextField("0.00", 10);
        JPasswordField password = new JPasswordField(12);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Cash in the drawer"));
        form.add(drawer);
        form.add(new JLabel("Your password"));
        form.add(password);
        if (JOptionPane.showConfirmDialog(this, form, "Open your shift", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return;
        char[] secret = password.getPassword();
        try {
            openShift(secret, Money.parse(drawer.getText()));
        } finally {
            java.util.Arrays.fill(secret, '\0');
        }
    }

    /** Opens the signed-in cashier's shift with the opening cash float. */
    void openShift(char[] password, BigDecimal openingCash) {
        try {
            store.accounts().openShift(session.get(), password, openingCash);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        refreshShift();
    }

    private void refreshShift() {
        try {
            shift = store.accounts().currentShift(session.get());
        } catch (RuntimeException failure) {
            shift = null;
        }
        boolean open = shift != null;
        banner.setBackground(open ? Theme.SUCCESS_BG : Theme.WARNING_BG);
        banner.setBorder(Theme.cardBorder(open ? new Color(185, 222, 200) : new Color(238, 208, 146), 10, 10, 16));
        shiftStatus.setForeground(open ? Theme.SUCCESS : Theme.WARNING);
        shiftDot.setColor(open ? Theme.SUCCESS : Theme.WARNING);
        shiftStatus.setText(open
                ? "Shift open since " + shift.getOpened().format(DateTimeFormatter.ofPattern("HH:mm"))
                  + "   |   " + shift.getEmployeeName() + "   |   float " + Money.money(shift.getOpeningCash())
                : "Your shift is not open. Open it with the cash in the drawer to start selling.");
        openShift.setText(open ? "My shift" : "Open shift");
    }

    private void requireShift() {
        refreshShift();
        if (shift == null) throw new IllegalStateException("Open your shift first, then take payment.");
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
            for (Category category : catalog.getMenu().getAvailableCategories()) {
                categoryIds.add(category.getCategoryId());
                categories.addItem(category.getName());
            }
        }
        categories.setSelectedIndex(selected > 0 && selected < categoryIds.size() ? selected : 0);
        displayMenu();
        refreshShift();
        if (chosenDiscount() == null)
            cart.setDiscountPolicyId(0);
        syncControls();
        try {
            updateBasket();
        } catch (RuntimeException failure) {
            cart.setPointsToRedeem(0);
            cart.setDiscountPolicyId(0);
            syncControls();
            updateBasket();
        }
        refreshPickups();
    }

    private void displayMenu() {
        int index = categories.getSelectedIndex();
        if (index < 0 || index >= categoryIds.size()) return;
        products.removeAll();
        if (catalog != null) {
            for (Product product : catalog.getMenu().searchMenu(search.getText())) {
                if (index > 0 && !product.getCategoryId().equals(categoryIds.get(index))) continue;
                String id = product.getProductId();
                boolean available = catalog.getMenu().isProductAvailable(id);
                String priceText = available ? Money.money(product.getBasePrice()) + " " + catalog.getCurrency() : "Sold out";
                String priceColor = available ? "#1B6E4A" : "#A62E25";
                JButton tile = new JButton("<html><div style='padding:1px'>"
                        + "<b style='font-size:11px;color:#183731'>" + Theme.escapeHtml(product.getName()) + "</b><br>"
                        + "<span style='font-size:9.5px;color:" + priceColor + "'>" + Theme.escapeHtml(priceText) + "</span>"
                        + "</div></html>");
                tile.setName("product-" + id);
                tile.setIcon(Icons.productBadge(product.getName(), available));
                tile.setIconTextGap(12);
                Color restBg = available ? Theme.SURFACE_ALT : new Color(242, 239, 233);
                tile.setBackground(restBg);
                tile.setForeground(GREEN);
                tile.setFont(Theme.font(Font.BOLD, 14f));
                tile.setHorizontalAlignment(SwingConstants.LEFT);
                tile.setVerticalAlignment(SwingConstants.CENTER);
                tile.setCursor(Cursor.getPredefinedCursor(available ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                tile.setBorder(Theme.cardBorder(available ? Theme.BORDER_STRONG : Theme.BORDER, 12, 11, 12));
                tile.setEnabled(available);
                if (available) Animations.installHoverFade(tile, restBg, Theme.GOLD_SOFT);
                tile.addActionListener(e -> runAction(() -> selectProduct(product)));
                products.add(tile);
            }
        }
        if (products.getComponentCount() == 0) {
            products.add(new JLabel(catalog == null || catalog.getMenu().getAvailableProducts().isEmpty()
                    ? "The menu is empty. A manager must add products first." : "No matching products"));
        }
        products.revalidate();
        products.repaint();
    }

    private void selectProduct(Product product) {
        new CustomizationDialog(this, product, catalog.getCurrency(), (quantity, notes, variant, options) -> {
            Map<String, Integer> extras = new LinkedHashMap<>();
            for (SelectedOption option : options) extras.put(option.getOption().getOptionId(), option.getQuantity());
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
        else cart.setQuantity(row, before.getQuantity() + (command.equals("+") ? 1 : -1));
        try {
            updateBasket();
        } catch (RuntimeException refused) {
            cart.setQuantity(row, before.getQuantity());
            updateBasket();
            throw refused;
        }
        if (row < lines.getRowCount()) basket.setRowSelectionInterval(row, row);
    }

    /** The discount picked for this basket, or null when there is none. */
    private LiveStore.DiscountView chosenDiscount() {
        if (catalog == null) return null;
        for (LiveStore.DiscountView view : catalog.getDiscounts()) {
            if (view.getPolicyId() == cart.getDiscountPolicyId()) return view;
        }
        return null;
    }

    private void updateBasket() {
        cart.setPickupName(pickup.getText());
        preview = cart.isEmpty() ? null : store.preview(session.get(), cart);
        lines.setRowCount(0);
        if (preview != null) {
            for (OrderItem item : preview.getItems()) {
                String size = item.getSelectedVariant() == null ? "" : " • " + item.getSelectedVariant().getSizeName();
                String extras = Money.describe(item);
                lines.addRow(new Object[]{item.getProduct().getName() + size + (extras.isEmpty() ? "" : " (" + extras + ")"),
                        item.getQuantity(), Money.money(item.calculateSubtotal())});
            }
        }
        String currency = catalog == null ? "" : " " + catalog.getCurrency();
        String discountText = preview == null || preview.calculateDiscount().signum() == 0 ? ""
                : "   Discount -" + Money.money(preview.calculateDiscount());
        totals.setText(preview == null ? "Basket empty" : "Subtotal " + Money.money(preview.calculateSubtotal())
                + discountText + "   Tax " + Money.money(preview.calculateTax()));
        boolean waiting = preview != null && cart.getDiscountPolicyId() > 0 && preview.calculateDiscount().signum() == 0
                && chosenDiscount() != null && chosenDiscount().needsApproval();
        discountNote.setText(waiting ? "A manager approves this discount at payment." : " ");
        total.setText("Total   " + (preview == null ? "0.00" : Money.money(preview.calculateTotal())) + currency);
        pay.setEnabled(preview != null && !busy);
        last.setEnabled(lastReceipt != null);
    }

    private void openCheckout() {
        updateBasket();
        if (preview == null) throw new IllegalStateException("Add at least one item first.");
        requireShift();
        boolean approval = store.discountNeedsApproval(session.get(), cart);
        CheckoutDialog dialog = new CheckoutDialog(this, preview,
                (method, username, password) -> checkout(method, username, password),
                catalog.getCurrency(), approval, customer == null ? null : customer.getFullName());
        dialog.setVisible(true);
    }

    /** Charges the basket. Used by the checkout window and by tests. */
    Receipt checkout(PaymentMethod method) {
        return checkout(method, null, null);
    }

    /** Charges the basket with a manager's sign-in for a discount that needs approval. */
    Receipt checkout(PaymentMethod method, String approverUsername, char[] approverPassword) {
        if (!allowed()) throw new SecurityException("Sign in at an authorized till to check out.");
        requireShift();
        cart.setPickupName(pickup.getText());
        Receipt receipt;
        try {
            receipt = store.checkout(session.get(), cart, method, approverUsername, approverPassword);
        } catch (IOException failure) {
            throw new IllegalStateException("Could not save the sale. Nothing was recorded; check the data folder.");
        }
        lastReceipt = receipt;
        cart.clear();
        customer = null;
        pickup.setText("");
        syncControls();
        SwingUtilities.invokeLater(() -> {
            refresh();
            receiptViewer.showReceipt(receipt);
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
                if (ticket.getStatus() == OrderStatus.READY) ready.addElement(ticket);
        } catch (RuntimeException failure) {
            controller.showError(message(failure));
        }
    }

    private void handOver() {
        PreparationTicket ticket = pickups.getSelectedValue();
        if (ticket == null) throw new IllegalArgumentException("Select a ready order first.");
        try {
            store.advanceTicket(session.get(), ticket.getTicketId(), OrderStatus.READY);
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
