package ui.gui;

import store.Accounts;

import java.awt.*;
import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;

/**
 * Every employee's recent cash shifts, for owners and managers: when each opened and closed,
 * the float, the cash expected and counted, and whether the drawer was over or short.
 */
public class ShiftManagementScreen extends BackOfficeScreen {
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.ENGLISH);
    private final Accounts accounts;
    private final SessionSource session;
    final DefaultTableModel rows = readOnly("Employee", "Opened", "Closed", "Float", "Expected", "Counted", "Difference");
    final JTable shiftTable = table(rows);
    final JLabel summary = new JLabel(" ");

    ShiftManagementScreen(Accounts accounts, SessionSource session) {
        this.accounts = accounts;
        this.session = session;
        JPanel list = section("Shifts");
        summary.setFont(summary.getFont().deriveFont(Font.BOLD));
        list.add(new JScrollPane(shiftTable), BorderLayout.CENTER);
        list.add(summary, BorderLayout.SOUTH);
        shiftTable.getColumnModel().getColumn(6).setCellRenderer(new DefaultTableCellRenderer() {
            @Override
            public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                                                           boolean focus, int row, int column) {
                Component cell = super.getTableCellRendererComponent(table, value, selected, focus, row, column);
                String text = value == null ? "" : value.toString();
                if (!selected) cell.setForeground(text.startsWith("-") ? BackOfficeScreen.ERROR : text.isEmpty() || text.equals("0.00")
                        ? Color.DARK_GRAY : BackOfficeScreen.SAVED);
                return cell;
            }
        });
        add(list, BorderLayout.CENTER);
    }

    @Override
    public void refresh() {
        List<Accounts.ShiftView> shifts = accounts.shifts(session.get());
        rows.setRowCount(0);
        BigDecimal net = BigDecimal.ZERO;
        int open = 0, shortShifts = 0;
        for (Accounts.ShiftView shift : shifts) {
            rows.addRow(new Object[]{shift.getEmployeeName(), WHEN.format(shift.getOpened()),
                    shift.open() ? "Still open" : WHEN.format(shift.getClosed()), Money.money(shift.getOpeningCash()),
                    Money.money(shift.getExpectedCash()),
                    shift.getCountedCash() == null ? "" : Money.money(shift.getCountedCash()),
                    shift.getDifference() == null ? "" : Money.money(shift.getDifference())});
            if (shift.open()) open++;
            if (shift.getDifference() != null) {
                net = net.add(shift.getDifference());
                if (shift.getDifference().signum() < 0) shortShifts++;
            }
        }
        String currency = accounts.currency();
        summary.setText(shifts.isEmpty() ? "No shifts yet. Cashiers open one on the till."
                : shifts.size() + " shifts, " + open + " open, " + shortShifts + " short   |   net difference "
                + Money.money(net) + " " + currency);
    }
}
