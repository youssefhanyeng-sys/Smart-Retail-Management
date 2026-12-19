package ui.gui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.function.Predicate;

/**
 * Shared layout for the live back-office screens: a white work area, labelled forms and one status
 * line that reports what was saved or why nothing was.
 */
abstract class BackOfficeScreen extends ManagementScreen {
    static final Color ERROR = new Color(160, 40, 30);
    static final Color SAVED = new Color(24, 95, 60);

    /** Shows the outcome of the last action. */
    final JLabel status = new JLabel(" ");
    /** Asks before a change that is hard to take back. Tests replace it. */
    Predicate<String> confirm = question -> JOptionPane.showConfirmDialog(this, question, "Please confirm",
            JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION;

    protected BackOfficeScreen() {
        setLayout(new BorderLayout(16, 12));
        setOpaque(false);
        status.setName("status");
        status.getAccessibleContext().setAccessibleName("Status");
        add(status, BorderLayout.SOUTH);
    }

    /** Reloads everything shown from the saved store. */
    public abstract void refresh();

    @FunctionalInterface
    protected interface Change { void run() throws IOException; }

    /** Runs a change, reloads the screen and reports the result on the status line. */
    protected final boolean save(String done, Change change) {
        try {
            change.run();
            refresh();
            report(done, false);
            return true;
        } catch (IOException failure) {
            report("Could not save. Check the data folder. Nothing was changed.", true);
        } catch (RuntimeException refused) {
            report(LivePOSScreen.message(refused), true);
        }
        return false;
    }

    protected final void report(String message, boolean error) {
        status.setText(message == null || message.isBlank() ? " " : message);
        status.setForeground(error ? ERROR : SAVED);
    }

    protected static JPanel section(String title) {
        JPanel panel = new JPanel(new BorderLayout(0, 10));
        panel.setBackground(Color.WHITE);
        panel.setBorder(new EmptyBorder(14, 16, 14, 16));
        if (title != null) {
            JLabel heading = new JLabel(title);
            heading.setFont(heading.getFont().deriveFont(Font.BOLD, 15f));
            panel.add(heading, BorderLayout.NORTH);
        }
        return panel;
    }

    /** A two-column form: label, field, label, field... */
    protected static JPanel form(Object... labelsAndFields) {
        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(3, 0, 3, 8);
        c.anchor = GridBagConstraints.WEST;
        for (int i = 0; i < labelsAndFields.length; i += 2) {
            c.gridy = i / 2;
            c.gridx = 0;
            c.weightx = 0;
            c.fill = GridBagConstraints.NONE;
            String label = (String) labelsAndFields[i];
            form.add(new JLabel(label), c);
            c.gridx = 1;
            c.weightx = 1;
            c.fill = GridBagConstraints.HORIZONTAL;
            JComponent field = (JComponent) labelsAndFields[i + 1];
            field.getAccessibleContext().setAccessibleName(label);
            form.add(field, c);
        }
        c.gridy = labelsAndFields.length / 2;
        c.gridx = 0;
        c.weighty = 1;
        form.add(Box.createGlue(), c);
        return form;
    }

    /** A label that wraps to the given width. */
    protected static JLabel note(String text, int width) {
        JLabel label = new JLabel("<html><div style='width:" + width + "px'>" + text + "</div></html>");
        label.setForeground(new Color(70, 70, 70));
        return label;
    }

    protected static JButton button(String text, Runnable action) {
        JButton button = new JButton(text);
        button.addActionListener(event -> action.run());
        return button;
    }

    protected static JTable table(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setRowHeight(28);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getTableHeader().setReorderingAllowed(false);
        table.setFillsViewportHeight(true);
        return table;
    }

    protected static DefaultTableModel readOnly(String... columns) {
        return new DefaultTableModel(columns, 0) {
            public boolean isCellEditable(int row, int column) { return false; }
        };
    }

    /** Reads a number, naming the field when it is not one. */
    protected static BigDecimal decimal(JTextField field, String label) {
        String text = field.getText().strip();
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(label + ": enter a number.");
        }
    }
}
