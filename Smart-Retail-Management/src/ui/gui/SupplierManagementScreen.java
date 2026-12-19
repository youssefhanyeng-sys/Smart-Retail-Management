package ui.gui;

import store.BackOffice;
import store.BackOffice.SupplierView;
import store.StaffSession;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * Suppliers: add, edit and deactivate them, and see what each one delivered. Deliveries
 * themselves are received on the Stock screen.
 */
public class SupplierManagementScreen extends BackOfficeScreen {
    private final BackOffice office;
    private final Supplier<StaffSession> session;
    private final DefaultTableModel rows = readOnly("Company", "Contact", "Phone", "Email", "Status");
    final JTable supplierTable = table(rows);
    final DefaultTableModel deliveries = readOnly("Received", "Invoice", "Lines", "Total", "Paid");
    private final List<SupplierView> shown = new ArrayList<>();
    final JTextField company = new JTextField(12);
    final JTextField contact = new JTextField(12);
    final JTextField phone = new JTextField(12);
    final JTextField email = new JTextField(12);
    final JTextField address = new JTextField(12);
    final JButton add = button("Add supplier", this::addSupplier);
    final JButton saveChanges = button("Save changes", this::saveChanges);
    final JButton deactivate = button("Deactivate", this::deactivate);
    private final JLabel deliveriesTitle = new JLabel("Deliveries");

    SupplierManagementScreen(BackOffice office, Supplier<StaffSession> session) {
        this.office = office;
        this.session = session;
        JPanel list = section("Suppliers");
        supplierTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) fillSelection();
        });
        JPanel tables = new JPanel(new GridLayout(2, 1, 0, 10));
        tables.setOpaque(false);
        tables.add(new JScrollPane(supplierTable));
        JPanel history = new JPanel(new BorderLayout(0, 6));
        history.setOpaque(false);
        deliveriesTitle.setFont(deliveriesTitle.getFont().deriveFont(Font.BOLD));
        history.add(deliveriesTitle, BorderLayout.NORTH);
        history.add(new JScrollPane(table(deliveries)), BorderLayout.CENTER);
        tables.add(history);
        list.add(tables, BorderLayout.CENTER);

        JPanel editor = section("Supplier");
        editor.add(form("Company", company, "Contact person", contact, "Phone", phone, "Email", email,
                "Address", address), BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(0, 1, 0, 6));
        buttons.setOpaque(false);
        buttons.add(add);
        buttons.add(saveChanges);
        buttons.add(deactivate);
        buttons.add(button("Clear form", this::clearForm));
        JPanel foot = new JPanel(new BorderLayout(0, 10));
        foot.setOpaque(false);
        foot.add(buttons, BorderLayout.NORTH);
        foot.add(note("Deactivated suppliers keep their past deliveries but cannot deliver again. "
                + "Receive deliveries on the Stock screen.", 240), BorderLayout.SOUTH);
        editor.add(foot, BorderLayout.SOUTH);
        editor.setPreferredSize(new Dimension(330, 0));
        add(list, BorderLayout.CENTER);
        add(editor, BorderLayout.EAST);
        enableSelected();
    }

    @Override
    public void refresh() {
        String picked = selected() == null ? null : selected().id();
        shown.clear();
        shown.addAll(office.suppliers(session.get()));
        rows.setRowCount(0);
        for (SupplierView view : shown)
            rows.addRow(new Object[]{view.name(), view.contact(), view.phone(), view.email(),
                    view.active() ? "Active" : "Inactive"});
        if (picked != null) select(picked);
        else fillSelection();
    }

    private SupplierView selected() {
        int row = supplierTable.getSelectedRow();
        return row < 0 || row >= shown.size() ? null : shown.get(row);
    }

    /** Selects a supplier by name. Exposed for tests. */
    void selectByName(String name) {
        for (int i = 0; i < shown.size(); i++)
            if (shown.get(i).name().equals(name)) supplierTable.setRowSelectionInterval(i, i);
    }

    private void select(String id) {
        for (int i = 0; i < shown.size(); i++)
            if (shown.get(i).id().equals(id)) supplierTable.setRowSelectionInterval(i, i);
        fillSelection();
    }

    private void fillSelection() {
        SupplierView view = selected();
        deliveries.setRowCount(0);
        if (view != null) {
            company.setText(view.name());
            contact.setText(view.contact());
            phone.setText(view.phone());
            email.setText(view.email());
            address.setText(view.address());
            for (var delivery : office.deliveries(session.get(), view.id()))
                deliveries.addRow(new Object[]{delivery.received(), delivery.invoice(), delivery.lines(),
                        Money.money(delivery.total()), Money.money(delivery.paid())});
            deliveriesTitle.setText("Deliveries from " + view.name() + " (" + deliveries.getRowCount() + ")");
        } else {
            deliveriesTitle.setText("Deliveries");
        }
        enableSelected();
    }

    private void enableSelected() {
        SupplierView view = selected();
        saveChanges.setEnabled(view != null && view.active());
        deactivate.setEnabled(view != null && view.active());
    }

    void clearForm() {
        supplierTable.clearSelection();
        for (JTextField field : new JTextField[]{company, contact, phone, email, address}) field.setText("");
        fillSelection();
    }

    void addSupplier() {
        String name = company.getText().strip();
        if (save(name + " added.", () -> office.addSupplier(session.get(), name, contact.getText(), phone.getText(),
                email.getText(), address.getText()))) selectByName(name);
    }

    void saveChanges() {
        SupplierView view = selected();
        if (view == null) {
            report("Select a supplier first.", true);
            return;
        }
        save(company.getText().strip() + " saved.", () -> office.updateSupplier(session.get(), view.id(),
                company.getText(), contact.getText(), phone.getText(), email.getText(), address.getText()));
    }

    void deactivate() {
        SupplierView view = selected();
        if (view == null || !confirm.test("Deactivate " + view.name() + "? Past deliveries stay on record.")) return;
        save(view.name() + " deactivated.", () -> office.deactivateSupplier(session.get(), view.id()));
    }
}
