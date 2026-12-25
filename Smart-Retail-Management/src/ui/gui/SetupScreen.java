package ui.gui;

import Setup.StoreSettings;
import ui.StoreSetup;

import java.awt.*;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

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
    private final JTextField[] inputs = {currency, opening, closing, tax, discount, days, footer,
            shopName, address, phone, email};
    private final JCheckBox loyalty = new JCheckBox("Enable loyalty");
    private final JButton save = new JButton("Save settings");
    private boolean saving;
    // Tests replace the dialog to read the message without a modal window.
    MessageListener invalidSetting = message -> JOptionPane.showMessageDialog(this, message,
            "Invalid store settings", JOptionPane.WARNING_MESSAGE);

    public SetupScreen(StoreSetup setup, Runnable onSaved) {
        this(setup, settings -> onSaved.run());
    }

    SetupScreen(StoreSetup setup, SettingsListener onSaved) {
        super(new GridBagLayout());
        setBackground(Theme.SURFACE);
        setBorder(Theme.cardBorder(Theme.BORDER, 14, 24, 28));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(0, 0, 4, 0);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.gridwidth = 2;
        c.gridx = 0;
        c.gridy = 0;
        c.weightx = 1;
        add(Theme.heading("Store configuration", 20f, Theme.INK), c);
        c.gridy++;
        c.insets = new Insets(0, 0, 14, 0);
        add(Theme.muted("Configure your shop defaults. You can update shop name and details later.", 13f), c);

        c.gridwidth = 1;
        field(c, "Currency code (e.g. EGP)", currency);
        field(c, "Opening time (24-hour, e.g. 8:00)", opening);
        field(c, "Closing time (24-hour, 24:00 = midnight)", closing);
        field(c, "Tax (%)", tax);
        field(c, "Maximum cashier discount (%)", discount);
        field(c, "Expiry warning days", days);
        field(c, "Receipt footer (optional)", footer);
        field(c, "Shop name (printed on receipts)", shopName);
        field(c, "Shop address", address);
        field(c, "Shop phone", phone);
        field(c, "Shop email", email);

        c.gridy++;
        c.gridx = 0;
        c.insets = new Insets(14, 0, 0, 12);
        loyalty.setOpaque(false);
        loyalty.setFont(Theme.font(Font.BOLD, 13f));
        loyalty.setForeground(Theme.TEXT);
        add(loyalty, c);

        c.gridx = 1;
        c.insets = new Insets(14, 0, 0, 0);
        Theme.stylePrimaryButton(save);
        add(save, c);

        c.gridy++;
        c.gridx = 0;
        c.gridwidth = 2;
        c.weighty = 1;
        add(Box.createVerticalGlue(), c);

        save.addActionListener(event -> submit(setup, onSaved));
    }

    private void field(GridBagConstraints c, String name, JTextField input) {
        c.gridy++;
        c.gridx = 0;
        c.weightx = 0;
        c.insets = new Insets(6, 0, 6, 16);
        JLabel label = new JLabel(name);
        label.setFont(Theme.font(Font.BOLD, 13f));
        label.setForeground(Theme.TEXT);
        label.setLabelFor(input);
        add(label, c);

        c.gridx = 1;
        c.weightx = 1;
        c.insets = new Insets(6, 0, 6, 0);
        Theme.styleField(input);
        add(input, c);
    }

    boolean isSaving() { return saving; }

    boolean hasDraft() {
        for (JTextField input : inputs) {
            if (!input.getText().isEmpty()) return true;
        }
        return loyalty.isSelected();
    }

    private void setFormEnabled(boolean enabled) {
        for (JTextField input : inputs) {
            input.setEnabled(enabled);
        }
        loyalty.setEnabled(enabled);
        save.setEnabled(enabled);
    }

    private void submit(StoreSetup setup, SettingsListener onSaved) {
        StoreSettings settings;
        try {
            settings = StoreSetup.parse(currency.getText(), opening.getText(), closing.getText(),
                    tax.getText(), discount.getText(), days.getText(), footer.getText(), loyalty.isSelected());
        } catch (StoreSetup.InvalidSetting invalid) {
            JTextField input;
            switch (invalid.field()) {
                case CURRENCY:
                    input = currency;
                    break;
                case OPENING:
                    input = opening;
                    break;
                case CLOSING:
                    input = closing;
                    break;
                case TAX:
                    input = tax;
                    break;
                case DISCOUNT:
                    input = discount;
                    break;
                case EXPIRY_DAYS:
                    input = days;
                    break;
                default:
                    throw new IllegalStateException("Unexpected value: " + (invalid.field()));
            }
            input.requestFocusInWindow();
            input.selectAll();
            invalidSetting.showMessage(invalid.getMessage());
            return;
        } catch (IllegalArgumentException invalid) {
            invalidSetting.showMessage("Check the store settings and try again.");
            return;
        } catch (ArithmeticException invalid) {
            invalidSetting.showMessage("Check the store settings and try again.");
            return;
        }
        StoreSetup.Details details = new StoreSetup.Details(shopName.getText(), address.getText(),
                phone.getText(), email.getText());
        try {
            StoreSetup.named(settings, details);
        } catch (IllegalArgumentException incomplete) {
            shopName.requestFocusInWindow();
            invalidSetting.showMessage(incomplete.getMessage());
            return;
        }
        saving = true;
        setFormEnabled(false);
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
                    onSaved.settingsSaved(settings);
                } catch (ExecutionException failure) {
                    saveFailed();
                } catch (InterruptedException failure) {
                    Thread.currentThread().interrupt();
                    saveFailed();
                }
            }
        }.execute();
    }

    private void saveFailed() {
        setFormEnabled(true);
        save.setText("Save settings");
        JOptionPane.showMessageDialog(this, "Could not save. Check the data directory "
                + "and reopen the store if another instance changed it.", "Save failed",
                JOptionPane.ERROR_MESSAGE);
    }
}
