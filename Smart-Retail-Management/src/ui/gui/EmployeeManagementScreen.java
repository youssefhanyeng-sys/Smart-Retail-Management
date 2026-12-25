package ui.gui;

import authentication_and_security.StaffAdministration.Role;
import business_errors.BusinessException;
import store.BackOffice.StaffMember;
import store.BackOffice;
import store.StaffSession;

import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

import static authentication_and_security.Permission.MANAGE_BUSINESS;

/** Staff accounts: add people, reset a forgotten password, edit contact details and deactivate. */
public class EmployeeManagementScreen extends BackOfficeScreen {
    private final BackOffice office;
    private final SessionSource session;
    private final DefaultTableModel rows = readOnly("Name", "Role", "Username", "Phone", "Email", "Status");
    final JTable staffTable = table(rows);
    private final List<StaffMember> shown = new ArrayList<>();

    final JComboBox<Role> role = new JComboBox<>();
    final JTextField fullName = new JTextField(16);
    final JTextField phone = new JTextField(16);
    final JTextField email = new JTextField(16);
    final JTextField username = new JTextField(16);
    final JPasswordField password = new JPasswordField(16);
    final JPasswordField repeat = new JPasswordField(16);
    final JButton add = button("Add staff member", () -> addStaff());
    final JButton saveContact = button("Save contact details", () -> saveContact());
    final JButton resetPassword = button("Set new password", () -> resetPassword());
    final JButton deactivate = button("Deactivate", () -> deactivate());

    EmployeeManagementScreen(BackOffice office, SessionSource session) {
        this.office = office;
        this.session = session;
        role.setRenderer((list, value, index, selected, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list, value == null ? "" : value.label(), index, selected, focus));

        JPanel list = section("Staff");
        staffTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) fillSelection();
        });
        list.add(new JScrollPane(staffTable), BorderLayout.CENTER);
        JPanel selected = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        selected.setOpaque(false);
        selected.add(new JLabel("Selected:"));
        selected.add(saveContact);
        selected.add(resetPassword);
        selected.add(deactivate);
        list.add(selected, BorderLayout.SOUTH);

        JPanel editor = section("Staff member");
        editor.add(form("Role", role, "Full name", fullName, "Phone", phone, "Email", email,
                "Username", username, "Password (8+ characters)", password, "Repeat password", repeat),
                BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(0, 1, 0, 6));
        buttons.setOpaque(false);
        buttons.add(add);
        buttons.add(button("Clear form", () -> clearForm()));
        buttons.add(note("Select someone in the list to edit them. Managers add cashiers and "
                + "baristas; the owner adds anyone.", 240));
        editor.add(buttons, BorderLayout.SOUTH);
        editor.setPreferredSize(new Dimension(330, 0));

        add(list, BorderLayout.CENTER);
        add(editor, BorderLayout.EAST);
    }

    @Override
    public void refresh() {
        StaffSession current = session.get();
        Role picked = (Role) role.getSelectedItem();
        role.removeAllItems();
        List<Role> roles = current.allows(MANAGE_BUSINESS) ? List.of(Role.values()) : List.of(Role.CASHIER, Role.BARISTA);
        for (Role choice : roles) {
            role.addItem(choice);
        }
        role.setSelectedItem(picked != null && roles.contains(picked) ? picked : Role.CASHIER);
        shown.clear();
        shown.addAll(office.staff(current));
        rows.setRowCount(0);
        for (StaffMember member : shown) {
            rows.addRow(new Object[]{member.getFullName(), member.getRole().label(), member.getUsername(), member.getPhone(),
                    member.getEmail(), member.isActive() ? "Active" : "Inactive"});
        }
        updateButtons();
    }

    private StaffMember selected() {
        int row = staffTable.getSelectedRow();
        return row < 0 ? null : shown.get(staffTable.convertRowIndexToModel(row));
    }

    void select(String username) {
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).getUsername().equals(username)) {
                int row = staffTable.convertRowIndexToView(i);
                staffTable.setRowSelectionInterval(row, row);
                return;
            }
        }
        throw new IllegalArgumentException("No staff member " + username);
    }

    private void fillSelection() {
        StaffMember member = selected();
        if (member != null) {
            fullName.setText(member.getFullName());
            phone.setText(member.getPhone());
            email.setText(member.getEmail());
            username.setText(member.getUsername());
            role.setSelectedItem(member.getRole());
        }
        updateButtons();
    }

    private void updateButtons() {
        StaffMember member = selected();
        boolean editable = member != null && member.isActive();
        saveContact.setEnabled(editable);
        resetPassword.setEnabled(editable);
        deactivate.setEnabled(editable && !member.getId().equals(session.get().getEmployeeId()));
        add.setEnabled(member == null);
    }

    private void clearForm() {
        staffTable.clearSelection();
        for (JTextField field : List.of(fullName, phone, email, username, password, repeat)) field.setText("");
        report(" ", false);
    }

    private char[] newPassword() {
        char[] secret = password.getPassword();
        char[] again = repeat.getPassword();
        try {
            if (!Arrays.equals(secret, again)) {
                Arrays.fill(secret, '\0');
                throw new IllegalArgumentException("Password: the two passwords do not match.");
            }
            return secret;
        } finally {
            Arrays.fill(again, '\0');
            password.setText("");
            repeat.setText("");
        }
    }

    private void addStaff() {
        String name = fullName.getText().strip();
        boolean added = save(name + " was added. They can sign in as " + username.getText().strip().toLowerCase(java.util.Locale.ROOT)
                + ".", () -> {
            try {
                office.addStaff(session.get(), (Role) role.getSelectedItem(), fullName.getText(), phone.getText(),
                        email.getText(), username.getText(), newPassword());
            } catch (BusinessException invalid) {
                throw invalid.getBusinessCode() == BusinessException.BusinessCode.INVALID_INPUT
                        ? new IllegalArgumentException("Check the full name, phone and email (name@example.com).")
                        : invalid;
            }
        });
        if (added) {
            String message = status.getText();
            clearForm();
            report(message, false);
        }
    }

    private void saveContact() {
        StaffMember member = selected();
        if (member == null) return;
        save("Contact details saved for " + fullName.getText().strip() + ".", () -> {
            try {
                office.updateContact(session.get(), member.getId(), fullName.getText(), phone.getText(), email.getText());
            } catch (BusinessException invalid) {
                throw invalid.getBusinessCode() == BusinessException.BusinessCode.INVALID_INPUT
                        ? new IllegalArgumentException("Check the full name, phone and email (name@example.com).")
                        : invalid;
            }
        });
    }

    private void resetPassword() {
        StaffMember member = selected();
        if (member == null) return;
        save("New password saved for " + member.getFullName() + ".",
                () -> office.resetPassword(session.get(), member.getId(), newPassword()));
    }

    private void deactivate() {
        StaffMember member = selected();
        if (member == null || !confirm.ask("Deactivate " + member.getFullName() + "? They can no longer sign in."))
            return;
        save(member.getFullName() + " is deactivated.", () -> office.deactivate(session.get(), member.getId()));
    }
}
