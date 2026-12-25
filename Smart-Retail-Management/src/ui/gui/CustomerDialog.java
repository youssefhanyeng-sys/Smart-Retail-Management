package ui.gui;

import store.LiveStore.CustomerView;
import store.LiveStore;
import store.StaffSession;

import java.awt.*;
import java.io.IOException;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * Finds a registered customer by name or phone, or registers a new one, so the sale earns
 * (or spends) their loyalty points. {@link #chosen()} is null when the cashier cancels.
 */
final class CustomerDialog extends JDialog {
    private final LiveStore store;
    private final StaffSession session;
    final JTextField search = new JTextField(18);
    final DefaultListModel<CustomerView> results = new DefaultListModel<>();
    final JList<CustomerView> list = new JList<>(results);
    final JTextField name = new JTextField(18);
    final JTextField phone = new JTextField(18);
    final JTextField email = new JTextField(18);
    final JCheckBox loyalty = new JCheckBox("Join loyalty and start collecting points", true);
    final JLabel status = new JLabel(" ");
    private CustomerView chosen;

    CustomerDialog(Component parent, LiveStore store, StaffSession session) {
        super(SwingUtilities.getWindowAncestor(parent), "Customer", ModalityType.APPLICATION_MODAL);
        this.store = store;
        this.session = session;
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        Keys.closeOnEscape(this);
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBorder(new EmptyBorder(18, 18, 18, 18));
        setContentPane(root);

        JPanel find = new JPanel(new BorderLayout(0, 8));
        find.setBorder(BorderFactory.createTitledBorder("Find a customer"));
        JPanel searchRow = new JPanel(new BorderLayout(8, 0));
        search.getAccessibleContext().setAccessibleName("Customer name or phone");
        searchRow.add(search, BorderLayout.CENTER);
        JButton go = new JButton("Search");
        go.addActionListener(e -> search());
        search.addActionListener(e -> search());
        searchRow.add(go, BorderLayout.EAST);
        find.add(searchRow, BorderLayout.NORTH);
        list.setVisibleRowCount(5);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        find.add(new JScrollPane(list), BorderLayout.CENTER);
        JPanel findActions = new JPanel(new GridLayout(1, 2, 8, 0));
        JButton use = new JButton("Use selected customer");
        use.addActionListener(e -> useSelected());
        JButton edit = new JButton("Edit selected");
        edit.addActionListener(e -> editSelected());
        list.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) useSelected();
            }
        });
        findActions.add(use);
        findActions.add(edit);
        find.add(findActions, BorderLayout.SOUTH);
        root.add(find, BorderLayout.NORTH);

        JPanel add = new JPanel(new GridLayout(0, 2, 8, 6));
        add.setBorder(BorderFactory.createTitledBorder("New customer"));
        add.add(new JLabel("Full name"));
        add.add(name);
        add.add(new JLabel("Phone"));
        add.add(phone);
        add.add(new JLabel("Email"));
        add.add(email);
        add.add(new JLabel());
        add.add(loyalty);
        add.add(new JLabel());
        JButton register = new JButton("Register and use");
        register.addActionListener(e -> register());
        add.add(register);
        root.add(add, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(status, BorderLayout.CENTER);
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dispose());
        bottom.add(cancel, BorderLayout.EAST);
        root.add(bottom, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(parent);
    }

    void search() {
        results.clear();
        try {
            for (CustomerView customer : store.findCustomers(session, search.getText())) results.addElement(customer);
            status.setText(results.isEmpty() ? "No customer matches. Register them below." : " ");
            if (!results.isEmpty()) list.setSelectedIndex(0);
        } catch (RuntimeException failure) {
            status.setText(POSScreen.message(failure));
        }
    }

    void editSelected() {
        CustomerView selected = list.getSelectedValue();
        if (selected == null) {
            status.setText("Search and select a customer first.");
            return;
        }
        JTextField editName = new JTextField(selected.getFullName(), 18);
        JTextField editPhone = new JTextField(selected.getPhone(), 18);
        JTextField editEmail = new JTextField(selected.getEmail(), 18);
        JCheckBox editLoyalty = new JCheckBox("Enrolled in loyalty", selected.isMember());
        if (selected.isMember()) editLoyalty.setEnabled(false);
        JPanel form = new JPanel(new GridLayout(0, 2, 8, 6));
        form.add(new JLabel("Full name"));
        form.add(editName);
        form.add(new JLabel("Phone"));
        form.add(editPhone);
        form.add(new JLabel("Email"));
        form.add(editEmail);
        form.add(new JLabel());
        form.add(editLoyalty);
        if (JOptionPane.showConfirmDialog(this, form, "Edit customer",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        try {
            CustomerView updated = store.updateCustomer(session, selected.getId(),
                    editName.getText(), editPhone.getText(), editEmail.getText(), editLoyalty.isSelected());
            int idx = list.getSelectedIndex();
            results.set(idx, updated);
            list.setSelectedIndex(idx);
            status.setText("Updated " + updated.getFullName() + ".");
        } catch (IOException failure) {
            status.setText("Could not save customer changes. Check the data folder.");
        } catch (RuntimeException failure) {
            status.setText(POSScreen.message(failure));
        }
    }

    void useSelected() {
        if (list.getSelectedValue() == null) {
            status.setText("Search and select a customer first.");
            return;
        }
        chosen = list.getSelectedValue();
        dispose();
    }

    void register() {
        try {
            chosen = store.registerCustomer(session, name.getText(), phone.getText(),
                    email.getText(), loyalty.isSelected());
            dispose();
        } catch (IOException failure) {
            status.setText("Could not save the customer. Check the data folder.");
        } catch (RuntimeException failure) {
            status.setText(POSScreen.message(failure));
        }
    }

    CustomerView chosen() { return chosen; }
}
