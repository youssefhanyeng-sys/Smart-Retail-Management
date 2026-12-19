package ui.gui;

import order.SelectedOption;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.Product;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.text.ParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class CustomizationDialog extends JDialog {
    @FunctionalInterface
    interface AddLine {
        void add(int quantity, String notes, DrinkVariant variant, List<SelectedOption> options);
    }

    private final JComboBox<String> sizes = new JComboBox<>();
    private final Map<DrinkOption, JSpinner> extras = new LinkedHashMap<>();
    private final JSpinner count = new JSpinner(new SpinnerNumberModel(1, 1, Integer.MAX_VALUE, 1));
    private final JTextField notes = new JTextField(18);
    private final JLabel error = new JLabel(" ");

    CustomizationDialog(Component parent, Product product, AddLine addLine) {
        this(parent, product, "EGP", addLine);
    }

    CustomizationDialog(Component parent, Product product, String currency, AddLine addLine) {
        super(SwingUtilities.getWindowAncestor(parent), product.getName(), ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        Keys.closeOnEscape(this);
        JPanel fields = new JPanel(new GridLayout(0, 2, 12, 10));
        fields.setBorder(new EmptyBorder(20, 20, 10, 20));
        List<DrinkVariant> variants = product instanceof MenuItem drink ? drink.getAvailableVariants() : List.of();
        if (product instanceof MenuItem drink) {
            for (DrinkVariant variant : variants)
                sizes.addItem(variant.getSizeName() + " • " + Money.money(variant.getPrice()) + " " + currency);
            fields.add(new JLabel("Size"));
            fields.add(sizes);
            for (var group : drink.getOptionGroups()) {
                for (DrinkOption option : group.getOptions()) {
                    if (!option.isAvailable()) continue;
                    int limit = Math.min(group.getMaxSelections(), option.getMaxSelection());
                    var spinner = new JSpinner(new SpinnerNumberModel(0, 0, limit, 1));
                    extras.put(option, spinner);
                    fields.add(new JLabel(option.getName() + " (+" + Money.money(option.getExtraPrice()) + ")"));
                    fields.add(spinner);
                }
            }
        }
        fields.add(new JLabel("Quantity"));
        fields.add(count);
        fields.add(new JLabel("Instructions"));
        fields.add(notes);
        JButton cancel = new JButton("Cancel");
        cancel.addActionListener(e -> dispose());
        JButton add = new JButton("Add to basket");
        add.addActionListener(e -> {
            try {
                count.commitEdit();
                List<SelectedOption> options = new ArrayList<>();
                for (var entry : extras.entrySet()) {
                    entry.getValue().commitEdit();
                    int n = (int) entry.getValue().getValue();
                    if (n > 0) options.add(new SelectedOption(entry.getKey(), n));
                }
                DrinkVariant variant = variants.isEmpty() ? null : variants.get(sizes.getSelectedIndex());
                addLine.add((int) count.getValue(), notes.getText().strip(), variant, options);
                add.setEnabled(false);
                dispose();
            } catch (ParseException invalid) {
                error.setText("Check the quantity and options.");
            } catch (IllegalArgumentException | IllegalStateException invalid) {
                error.setText(invalid.getMessage());
            }
        });
        fields.add(cancel);
        fields.add(add);
        add(fields, BorderLayout.CENTER);
        error.setBorder(new EmptyBorder(4, 20, 12, 20));
        add(error, BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(parent);
    }
}
