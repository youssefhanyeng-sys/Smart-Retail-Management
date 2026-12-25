package ui.gui;

import inventory.MeasurementUnit;
import store.BackOffice.StockView;
import store.BackOffice.SupplierView;
import store.BackOffice;

import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;

import static store.BackOffice.unitLabel;

/** Stock items and deliveries. Quantities are in grams, millilitres or pieces. */
public class InventoryManagementScreen extends BackOfficeScreen {
    private final BackOffice office;
    private final SessionSource session;
    private final DefaultTableModel rows = readOnly("Stock item", "On hand", "Reorder at", "Order up to", "Expires", "Status");
    final JTable stockTable = table(rows);
    private final List<StockView> shown = new ArrayList<>();

    final JTextField itemName = new JTextField(14);
    final JComboBox<MeasurementUnit> unit = new JComboBox<>(new MeasurementUnit[]{
            MeasurementUnit.GRAM, MeasurementUnit.MILLILITER, MeasurementUnit.PIECE});
    final JTextField reorder = new JTextField(14);
    final JTextField target = new JTextField(14);
    final JCheckBox perishable = new JCheckBox("Yes, deliveries need a date");

    final JComboBox<StockView> deliveryItem = new JComboBox<>();
    final JTextField quantity = new JTextField(14);
    final JTextField unitCost = new JTextField(14);
    final JTextField expiry = new JTextField(14);
    final JComboBox<SupplierView> supplier = new JComboBox<>();
    final JTextField invoice = new JTextField(14);
    final JTextField supplierName = new JTextField(14);
    final JTextField supplierPhone = new JTextField(14);
    final JTextField wasteQuantity = new JTextField(14);
    final JTextField wasteReason = new JTextField(14);

    InventoryManagementScreen(BackOffice office, SessionSource session) {
        this.office = office;
        this.session = session;
        unit.setRenderer(new UnitRenderer());

        JPanel list = section("Stock on hand");
        stockTable.getColumnModel().getColumn(5).setCellRenderer(new StatusBadgeRenderer());
        list.add(Theme.styleScroll(new JScrollPane(stockTable)), BorderLayout.CENTER);
        JPanel listFooter = new JPanel(new BorderLayout(10, 0));
        listFooter.setOpaque(false);
        JLabel footnote = Theme.muted("Amounts are in grams (g), millilitres (ml) or pieces (pcs). Expired batches are not counted.", 12f);
        footnote.setBorder(new javax.swing.border.EmptyBorder(4, 2, 0, 2));
        listFooter.add(footnote, BorderLayout.CENTER);
        JButton editStockBtn = Theme.secondaryButton("Edit selected");
        editStockBtn.addActionListener(e -> editSelectedStock());
        listFooter.add(editStockBtn, BorderLayout.EAST);
        list.add(listFooter, BorderLayout.SOUTH);

        JPanel delivery = tabPanel();
        expiry.setToolTipText("YYYY-MM-DD, for example 2027-01-31");
        delivery.add(form("Supplier", supplier, "Invoice number", invoice, "Stock item", deliveryItem,
                "Quantity", quantity, "Cost of one unit", unitCost,
                "Expiry date (YYYY-MM-DD)", expiry), BorderLayout.CENTER);
        JButton receiveBtn = Theme.primaryButton("Receive delivery");
        receiveBtn.setIcon(Icons.of(Icons.Glyph.CHECK, 15, Color.WHITE));
        receiveBtn.setIconTextGap(7);
        receiveBtn.addActionListener(e -> receive());
        delivery.add(receiveBtn, BorderLayout.SOUTH);
        deliveryItem.addActionListener(e -> describeUnit());

        JPanel waste = tabPanel();
        waste.add(form("Quantity (selected item)", wasteQuantity, "Reason", wasteReason), BorderLayout.CENTER);
        JButton wasteBtn = Theme.secondaryButton("Record waste");
        Theme.styleDangerButton(wasteBtn);
        wasteBtn.setIcon(Icons.of(Icons.Glyph.TRASH, 14, Theme.DANGER));
        wasteBtn.setIconTextGap(7);
        wasteBtn.addActionListener(e -> recordWaste());
        waste.add(wasteBtn, BorderLayout.SOUTH);

        JPanel suppliers = tabPanel();
        suppliers.add(form("Company", supplierName, "Phone", supplierPhone), BorderLayout.CENTER);
        JPanel supplierButtons = new JPanel(new GridLayout(0, 1, 0, 6));
        supplierButtons.setOpaque(false);
        JButton supplierBtn = Theme.primaryButton("Add supplier");
        supplierBtn.setIcon(Icons.of(Icons.Glyph.PLUS, 14, Color.WHITE));
        supplierBtn.setIconTextGap(7);
        supplierBtn.addActionListener(e -> addSupplier());
        supplierButtons.add(supplierBtn);
        JButton editSupplierBtn = Theme.secondaryButton("Edit selected supplier");
        editSupplierBtn.addActionListener(e -> editSelectedSupplier());
        supplierButtons.add(editSupplierBtn);
        suppliers.add(supplierButtons, BorderLayout.SOUTH);

        JPanel create = tabPanel();
        create.add(form("Name", itemName, "Counted in", unit, "Reorder at", reorder,
                "Order up to", target, "Expires", perishable), BorderLayout.CENTER);
        JButton addItemBtn = Theme.primaryButton("Add stock item");
        addItemBtn.setIcon(Icons.of(Icons.Glyph.PLUS, 14, Color.WHITE));
        addItemBtn.setIconTextGap(7);
        addItemBtn.addActionListener(e -> addItem());
        create.add(addItemBtn, BorderLayout.SOUTH);

        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(Theme.font(Font.BOLD, 12.5f));
        tabs.addTab("Delivery", delivery);
        tabs.addTab("Waste", waste);
        tabs.addTab("Supplier", suppliers);
        tabs.addTab("New item", create);

        JPanel side = section("Manage inventory");
        side.add(tabs, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(380, 0));

        add(list, BorderLayout.CENTER);
        add(side, BorderLayout.EAST);
    }

    private static JPanel tabPanel() {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setOpaque(false);
        panel.setBorder(new javax.swing.border.EmptyBorder(14, 4, 4, 4));
        return panel;
    }

    private static final class StatusBadgeRenderer extends javax.swing.table.DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            String text = value == null ? "" : value.toString();
            boolean low = "Reorder".equalsIgnoreCase(text);
            JLabel badge = Theme.pill(text, low ? Theme.WARNING : Theme.SUCCESS,
                    low ? Theme.WARNING_BG : Theme.SUCCESS_BG);
            JPanel cell = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 6));
            cell.setOpaque(true);
            cell.setBackground(isSelected ? Theme.INK_SOFT : (row % 2 == 0 ? Theme.SURFACE : Theme.SURFACE_ALT));
            cell.add(badge);
            return cell;
        }
    }

    @Override
    public void refresh() {
        Object picked = deliveryItem.getSelectedItem();
        shown.clear();
        shown.addAll(office.stock(session.get()));
        rows.setRowCount(0);
        deliveryItem.removeAllItems();
        for (StockView item : shown) {
            String label = " " + unitLabel(item.getUnit());
            rows.addRow(new Object[]{item.getName(), item.getOnHand().toPlainString() + label,
                    item.getReorderLevel().toPlainString() + label, item.getTargetLevel().toPlainString() + label,
                    item.isPerishable() ? "Yes" : "No", item.low() ? "Reorder" : "OK"});
            deliveryItem.addItem(item);
        }
        if (picked instanceof StockView) {
            StockView view = (StockView) picked;
            for (StockView stockView : shown) {
                if (stockView.getId().equals(view.getId())) {
                    deliveryItem.setSelectedItem(stockView);
                    break;
                }
            }
        }
        Object pickedSupplier = supplier.getSelectedItem();
        supplier.removeAllItems();
        try {
            for (SupplierView view : office.suppliers(session.get())) if (view.isActive()) supplier.addItem(view);
        } catch (SecurityException notAllowed) {
            // Only staff who record purchases see suppliers.
        }
        if (pickedSupplier instanceof SupplierView) {
            SupplierView view = (SupplierView) pickedSupplier;
            for (int i = 0; i < supplier.getItemCount(); i++)
                if (supplier.getItemAt(i).getId().equals(view.getId())) supplier.setSelectedIndex(i);
        }
        describeUnit();
    }

    private void editSelectedStock() {
        int row = stockTable.getSelectedRow();
        if (row < 0) {
            report("Select a stock item in the table first.", true);
            return;
        }
        StockView item = shown.get(stockTable.convertRowIndexToModel(row));
        JTextField nameField = new JTextField(item.getName(), 16);
        JTextField reorderField = new JTextField(item.getReorderLevel().toPlainString(), 10);
        JTextField targetField = new JTextField(item.getTargetLevel().toPlainString(), 10);
        JPanel panel = form("Name", nameField, "Reorder at (" + unitLabel(item.getUnit()) + ")", reorderField,
                "Order up to (" + unitLabel(item.getUnit()) + ")", targetField);
        if (JOptionPane.showConfirmDialog(this, panel, "Edit stock item",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            save("Updated " + nameField.getText().strip() + ".",
                    () -> office.updateStockItem(session.get(), item.getId(), nameField.getText(),
                            decimal(reorderField, "Reorder at"), decimal(targetField, "Order up to")));
        }
    }

    private void editSelectedSupplier() {
        SupplierView picked = (SupplierView) supplier.getSelectedItem();
        if (picked == null) {
            report("Choose a supplier in the Delivery tab first.", true);
            return;
        }
        JTextField companyField = new JTextField(picked.getName(), 18);
        JTextField contactField = new JTextField(picked.getContact(), 18);
        JTextField phoneField = new JTextField(picked.getPhone(), 18);
        JTextField emailField = new JTextField(picked.getEmail(), 18);
        JTextField addressField = new JTextField(picked.getAddress(), 18);
        JPanel panel = form("Company", companyField, "Contact person", contactField,
                "Phone", phoneField, "Email", emailField, "Address", addressField);
        if (JOptionPane.showConfirmDialog(this, panel, "Edit supplier",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            save("Updated supplier " + companyField.getText().strip() + ".",
                    () -> office.updateSupplier(session.get(), picked.getId(), companyField.getText(),
                            contactField.getText(), phoneField.getText(), emailField.getText(), addressField.getText()));
        }
    }

    private void addSupplier() {
        String name = supplierName.getText().strip();
        if (save(name + " added as a supplier.", () -> office.addSupplier(session.get(), name, "",
                supplierPhone.getText(), "", ""))) {
            supplierName.setText("");
            supplierPhone.setText("");
            for (int i = 0; i < supplier.getItemCount(); i++)
                if (supplier.getItemAt(i).getName().equals(name)) supplier.setSelectedIndex(i);
        }
    }

    private void recordWaste() {
        StockView item = (StockView) deliveryItem.getSelectedItem();
        if (item == null) {
            report("Choose the stock item in the delivery form first.", true);
            return;
        }
        if (save("Recorded " + wasteQuantity.getText().strip() + " " + unitLabel(item.getUnit()) + " of "
                + item.getName() + " as waste.", () -> office.recordWaste(session.get(), item.getId(),
                decimal(wasteQuantity, "Quantity"), wasteReason.getText()))) {
            wasteQuantity.setText("");
            wasteReason.setText("");
        }
    }

    private void describeUnit() {
        StockView item = (StockView) deliveryItem.getSelectedItem();
        unitCost.setToolTipText(item == null ? null : "Price of one " + unitLabel(item.getUnit()));
        quantity.setToolTipText(item == null ? null : "In " + unitLabel(item.getUnit()));
    }

    private void addItem() {
        String name = itemName.getText().strip();
        if (save(name + " added. Record a delivery to put it in stock.", () -> office.addStockItem(session.get(),
                itemName.getText(), (MeasurementUnit) unit.getSelectedItem(), decimal(reorder, "Reorder at"),
                decimal(target, "Order up to"), perishable.isSelected()))) {
            itemName.setText("");
            reorder.setText("");
            target.setText("");
            perishable.setSelected(false);
        }
    }

    private void receive() {
        StockView item = (StockView) deliveryItem.getSelectedItem();
        if (item == null) {
            report("Add a stock item first.", true);
            return;
        }
        SupplierView from = (SupplierView) supplier.getSelectedItem();
        if (from == null) {
            report("Add the supplier first, under New supplier.", true);
            return;
        }
        if (save("Received " + quantity.getText().strip() + " " + unitLabel(item.getUnit()) + " of " + item.getName() + ".",
                () -> office.receiveStock(session.get(), from.getId(), invoice.getText(), item.getId(),
                        decimal(quantity, "Quantity"), decimal(unitCost, "Cost of one unit"), date()))) {
            for (JTextField field : List.of(quantity, unitCost, expiry, invoice)) field.setText("");
        }
    }

    private LocalDate date() {
        String text = expiry.getText().strip();
        if (text.isEmpty()) return null;
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException invalid) {
            throw new IllegalArgumentException("Expiry date: use YYYY-MM-DD, for example 2027-01-31.");
        }
    }

    /** Shows a full description of each unit in the drop-down list. */
    private static class UnitRenderer extends DefaultListCellRenderer {
        @Override
        public Component getListCellRendererComponent(JList<?> list, Object value, int index,
                boolean selected, boolean focus) {
            String text = "Pieces (croissants, bottles)";
            if (value == null) {
                text = "";
            } else if (value == MeasurementUnit.GRAM) {
                text = "Grams (beans, sugar)";
            } else if (value == MeasurementUnit.MILLILITER) {
                text = "Millilitres (milk, syrup)";
            }
            return super.getListCellRendererComponent(list, text, index, selected, focus);
        }
    }
}
