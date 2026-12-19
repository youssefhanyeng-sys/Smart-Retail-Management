package ui.gui;

import Setup.StoreSettings;
import ui.StoreSetup;
import javax.swing.*;
import java.awt.*;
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
    private final JTextField shopName = new JTextField();
    private final JTextField address = new JTextField();
    private final JTextField phone = new JTextField();
    private final JTextField email = new JTextField();
    private final JCheckBox loyalty = new JCheckBox("Enable loyalty");
    private final JButton save = new JButton("Save settings");
    private boolean saving;
    // Tests replace the dialog to read the message without a modal window.
    Consumer<String> invalidSetting = message -> JOptionPane.showMessageDialog(this, message,
            "Invalid store settings", JOptionPane.WARNING_MESSAGE);

    public SetupScreen(StoreSetup setup, Runnable onSaved) {
        this(setup, settings -> onSaved.run());
    }

    SetupScreen(StoreSetup setup, Consumer<StoreSettings> onSaved) {
        super(new GridLayout(0, 2, 12, 10));
        setBackground(Color.WHITE);
        loyalty.setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));
        field("Currency code (e.g. EGP)", currency);
        field("Opening time (24-hour, e.g. 8:00)", opening);
        field("Closing time (24-hour, 24:00 = midnight)", closing);
        field("Tax (%)", tax);
        field("Maximum cashier discount (%)", discount);
        field("Expiry warning days", days);
        field("Receipt footer (optional)", footer);
        field("Shop name (printed on receipts)", shopName);
        field("Shop address", address);
        field("Shop phone", phone);
        field("Shop email", email);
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
        } catch (StoreSetup.InvalidSetting invalid) {
            JTextField input = switch (invalid.field()) {
                case CURRENCY -> currency;
                case OPENING -> opening;
                case CLOSING -> closing;
                case TAX -> tax;
                case DISCOUNT -> discount;
                case EXPIRY_DAYS -> days;
            };
            input.requestFocusInWindow();
            input.selectAll();
            invalidSetting.accept(invalid.getMessage());
            return;
        } catch (IllegalArgumentException | ArithmeticException invalid) {
            invalidSetting.accept("Check the store settings and try again.");
            return;
        }
        StoreSetup.Details details = new StoreSetup.Details(shopName.getText(), address.getText(),
                phone.getText(), email.getText());
        try {
            StoreSetup.named(settings, details);
        } catch (IllegalArgumentException incomplete) {
            shopName.requestFocusInWindow();
            invalidSetting.accept(incomplete.getMessage());
            return;
        }
        saving = true;
        for (Component component : getComponents()) component.setEnabled(false);
        save.setText("Saving…");
        new SwingWorker<Void, Void>() {
            protected Void doInBackground() throws java.io.IOException {
                setup.save(settings, details);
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
