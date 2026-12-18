package ui.gui;

import customer_loyalty.Customer;
import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import ui.console.DemoShop;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.function.IntConsumer;

/** Training customer directory. Selection and order history use permanent IDs. */
public final class CustomerScreen extends JPanel {
    private static final Color INK = new Color(24, 55, 49);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM HH:mm");
    private final CustomerManager customers;
    private final LoyaltyService loyalty;
    private final DemoShop shop;
    private final ScreenController controller;
    private final IntConsumer selectForOrder;
    private final JTextField query = new JTextField();
    private final DefaultListModel<Customer> matches = new DefaultListModel<>();
    private final JList<Customer> directory = new JList<>(matches);
    private final JLabel name = new JLabel();
    private final JLabel contact = new JLabel();
    private final JLabel membership = new JLabel();
    private final JLabel feedback = new JLabel(" ");
    private final JButton edit = new JButton("Edit profile");
    private final JButton enroll = new JButton("Enroll in loyalty");
    private final JButton use = new JButton("Use for order");
    private final DefaultTableModel history = new DefaultTableModel(
            new String[]{"Order", "Receipt", "Date", "Status", "Paid", "Refunded"}, 0) {
        public boolean isCellEditable(int row, int column) { return false; }
    };

    CustomerScreen(CustomerManager customers, LoyaltyService loyalty, DemoShop shop,
                   ScreenController controller, IntConsumer selectForOrder) {
        super(new BorderLayout(14, 10));
        this.customers = customers;
        this.loyalty = loyalty;
        this.shop = shop;
        this.controller = controller;
        this.selectForOrder = selectForOrder;
        setOpaque(false);
        add(directoryPanel(), BorderLayout.WEST);
        add(profilePanel(), BorderLayout.CENTER);
        add(feedback, BorderLayout.SOUTH);
    }

    private JPanel directoryPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setOpaque(false);
        panel.setPreferredSize(new Dimension(235, 340));
        JPanel filters = new JPanel(new GridLayout(0, 1, 0, 5));
        filters.setOpaque(false);
        JLabel label = new JLabel("Name or phone");
        label.setLabelFor(query);
        filters.add(label);
        query.addActionListener(e -> searchCustomer());
        filters.add(query);
        JPanel buttons = new JPanel(new GridLayout(1, 2, 6, 0));
        buttons.setOpaque(false);
        JButton search = new JButton("Search");
        search.addActionListener(e -> searchCustomer());
        JButton reset = new JButton("Show all");
        reset.addActionListener(e -> {
            query.setText("");
            searchCustomer();
        });
        buttons.add(search);
        buttons.add(reset);
        filters.add(buttons);
        panel.add(filters, BorderLayout.NORTH);
        directory.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        directory.setCellRenderer((list, customer, index, selected, focus) -> {
            JLabel row = new JLabel("#" + customer.getCustomerId() + "   " + customer.getFullName());
            row.setOpaque(true);
            row.setBorder(new EmptyBorder(11, 10, 11, 10));
            row.setBackground(selected ? INK : Color.WHITE);
            row.setForeground(selected ? Color.WHITE : INK);
            return row;
        });
        directory.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) displayProfile();
        });
        panel.add(new JScrollPane(directory), BorderLayout.CENTER);
        JButton register = new JButton("New customer");
        register.addActionListener(e -> registerCustomer());
        panel.add(register, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel profilePanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBorder(new EmptyBorder(16, 16, 16, 16));
        panel.setBackground(Color.WHITE);
        JPanel details = new JPanel(new GridLayout(0, 1, 0, 6));
        details.setOpaque(false);
        name.setFont(name.getFont().deriveFont(Font.BOLD, 19f));
        name.setForeground(INK);
        membership.setForeground(INK);
        details.add(name);
        details.add(contact);
        details.add(membership);
        JPanel actions = new JPanel(new GridLayout(1, 2, 6, 0));
        actions.setOpaque(false);
        edit.addActionListener(e -> {
            Customer customer = selected();
            if (customer != null) openForm(customer);
        });
        enroll.addActionListener(e -> {
            Customer customer = selected();
            if (customer == null) return;
            loyalty.enrollCustomer(customer.getCustomerId());
            displayProfile();
        });
        actions.add(edit);
        actions.add(enroll);
        details.add(actions);
        details.add(new JLabel("Order history   •   EGP"));
        panel.add(details, BorderLayout.NORTH);
        JTable orders = new JTable(history);
        orders.setRowHeight(28);
        orders.getTableHeader().setReorderingAllowed(false);
        int[] widths = {52, 62, 98, 104, 70, 82};
        for (int i = 0; i < widths.length; i++) orders.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        orders.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        orders.setFillsViewportHeight(true);
        JScrollPane scroll = new JScrollPane(orders);
        scroll.setPreferredSize(new Dimension(460, 155));
        panel.add(scroll, BorderLayout.CENTER);
        JPanel checkout = new JPanel(new GridLayout(1, 2, 6, 0));
        checkout.setOpaque(false);
        JButton guest = new JButton("Use guest");
        guest.addActionListener(e -> {
            if (authorized()) selectForOrder.accept(0);
        });
        use.setBackground(INK);
        use.setForeground(Color.WHITE);
        use.addActionListener(e -> {
            Customer customer = selected();
            if (customer != null) selectForOrder.accept(customer.getCustomerId());
        });
        checkout.add(guest);
        checkout.add(use);
        panel.add(checkout, BorderLayout.SOUTH);
        return panel;
    }

    private boolean authorized() {
        if (controller.currentScreen() != Screen.CUSTOMERS) return false;
        if (controller.checkAccess("customers")) return true;
        controller.refreshCurrentScreen();
        matches.clear();
        return false;
    }

    private Customer selected() {
        if (!authorized()) return null;
        Customer customer = directory.getSelectedValue();
        if (customer != null && !customer.getActive()) {
            directory.clearSelection();
            feedback.setText("This customer is inactive. Search again.");
            return null;
        }
        return customer;
    }

    void refresh() {
        Customer previous = directory.getSelectedValue();
        reload(previous == null ? 0 : previous.getCustomerId());
    }

    public void searchCustomer() { reload(0); }

    private void reload(int preferredId) {
        if (!authorized()) return;
        matches.clear();
        matches.addAll(customers.searchActive(query.getText()));
        int row = 0;
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i).getCustomerId() == preferredId) row = i;
        }
        if (!matches.isEmpty()) {
            directory.setSelectedIndex(row);
            directory.ensureIndexIsVisible(row);
        } else displayProfile();
    }

    private void displayProfile() {
        Customer customer = selected();
        history.setRowCount(0);
        edit.setEnabled(customer != null);
        enroll.setEnabled(false);
        use.setEnabled(customer != null && controller.checkAccess("pos"));
        feedback.setText("Training only. Use fictional contact details.");
        if (customer == null) {
            name.setText("No customer selected");
            contact.setText("Search again or create a profile.");
            membership.setText(" ");
            return;
        }
        int id = customer.getCustomerId();
        name.setText(customer.getFullName() + "   •   #" + id);
        contact.setText(customer.getPhone() + "   |   " + customer.getEmail());
        var account = loyalty.findAccount(id);
        enroll.setEnabled(account == null);
        membership.setText(account == null ? "Not enrolled in loyalty"
                : "Points: " + account.getPointsBalance() + "    •    " + account.getTier());
        for (var order : shop.customerHistory(id)) {
            history.addRow(new Object[]{order.orderNumber(), order.receiptNumber(), DATE.format(order.issuedAt()),
                    order.status(), POSScreen.money(order.total()), POSScreen.money(order.refunded())});
        }
    }

    public void registerCustomer() {
        if (authorized()) openForm(null);
    }

    private void openForm(Customer original) {
        boolean creating = original == null;
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(this),
                creating ? "New customer" : "Edit customer", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.setBorder(new EmptyBorder(18, 22, 18, 22));
        JTextField fullName = field(form, "Full name", creating ? "" : original.getFullName());
        JTextField phone = field(form, "Mobile phone (11 digits)", creating ? "" : original.getPhone());
        JTextField email = field(form, "Email", creating ? "" : original.getEmail());
        JCheckBox join = new JCheckBox("Enroll in loyalty");
        if (creating) form.add(join);
        JLabel problem = new JLabel("All fields are required. Use fictional details.");
        problem.setForeground(new Color(135, 59, 30));
        form.add(problem);
        JButton save = new JButton(creating ? "Register" : "Save changes");
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dialog.dispose());
        save.addActionListener(e -> {
            if (!authorized()) {
                dialog.dispose();
                return;
            }
            try {
                Customer saved = customers.saveProfile(creating ? null : original.getCustomerId(),
                        fullName.getText(), phone.getText(), email.getText());
                if (creating && join.isSelected()) loyalty.enrollCustomer(saved.getCustomerId());
                save.setEnabled(false);
                dialog.dispose();
                query.setText("");
                reload(saved.getCustomerId());
                feedback.setText(creating ? "Customer registered." : "Profile updated.");
            } catch (IllegalArgumentException invalid) {
                problem.setText(invalid.getMessage());
                dialog.pack();
            }
        });
        JPanel buttons = new JPanel(new GridLayout(1, 2, 8, 0));
        buttons.add(cancel);
        buttons.add(save);
        form.add(buttons);
        dialog.setContentPane(form);
        dialog.getRootPane().setDefaultButton(save);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private static JTextField field(JPanel form, String title, String value) {
        JTextField input = new JTextField(value, 32);
        JLabel label = new JLabel(title);
        label.setLabelFor(input);
        form.add(label);
        form.add(input);
        return input;
    }
}
