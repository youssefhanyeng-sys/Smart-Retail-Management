package ui.gui;

import Setup.StoreSettings;
import ui.StoreSetup;
import javax.swing.*;
import java.awt.*;
import java.time.format.DateTimeParseException;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public class SetupScreen extends JPanel {
    private final JTextField currency = new JTextField(16);
    private final JTextField opening = new JTextField();
    private final JTextField closing = new JTextField();
    private final JTextField tax = new JTextField();
    private final JTextField discount = new JTextField();
    private final JTextField days = new JTextField();
    private final JTextField footer = new JTextField();
    private final JCheckBox loyalty = new JCheckBox("Enable loyalty");
    private final JButton save = new JButton("Save settings");
    private boolean saving;

    public SetupScreen(StoreSetup setup, Runnable onSaved) {
        this(setup, settings -> onSaved.run());
    }

    SetupScreen(StoreSetup setup, Consumer<StoreSettings> onSaved) {
        super(new GridLayout(0, 2, 12, 10));
        setBackground(Color.WHITE);
        loyalty.setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));
        field("Currency code (e.g. EGP)", currency);
        field("Opening time (HH:mm)", opening);
        field("Closing time (HH:mm)", closing);
        field("Tax (%)", tax);
        field("Maximum cashier discount (%)", discount);
        field("Expiry warning days", days);
        field("Receipt footer (optional)", footer);
        add(loyalty);
        add(save);
        save.addActionListener(event -> submit(setup, onSaved));
    }

    private void field(String name, JTextField input) {
        JLabel label = new JLabel(name);
        label.setFont(label.getFont().deriveFont(14f));
        input.setFont(input.getFont().deriveFont(15f));
        label.setLabelFor(input);
        add(label);
        add(input);
    }

    boolean isSaving() { return saving; }

    boolean hasDraft() {
        for (Component field : getComponents()) {
            if (field instanceof JTextField input && !input.getText().isEmpty()) return true;
        }
        return loyalty.isSelected();
    }

    private void submit(StoreSetup setup, Consumer<StoreSettings> onSaved) {
        StoreSettings settings;
        try {
            settings = StoreSetup.parse(currency.getText(), opening.getText(), closing.getText(),
                    tax.getText(), discount.getText(), days.getText(), footer.getText(), loyalty.isSelected());
        } catch (DateTimeParseException | IllegalArgumentException | ArithmeticException invalid) {
            JOptionPane.showMessageDialog(this, "Check the currency code, 24-hour times, percentages "
                    + "(0–100) and whole days (0 or more).", "Invalid settings", JOptionPane.WARNING_MESSAGE);
            return;
        }
        saving = true;
        for (Component component : getComponents()) component.setEnabled(false);
        save.setText("Saving…");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws java.io.IOException {
                setup.save(settings);
                return null;
            }

            protected void done() {
                saving = false;
                try {
                    get();
                    onSaved.accept(settings);
                } catch (ExecutionException | InterruptedException failure) {
                    if (failure instanceof InterruptedException) Thread.currentThread().interrupt();
                    for (Component component : getComponents()) component.setEnabled(true);
                    save.setText("Save settings");
                    JOptionPane.showMessageDialog(SetupScreen.this, "Could not save. Check the data directory "
                            + "and reopen the store if another instance changed it.", "Save failed",
                            JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }

}
