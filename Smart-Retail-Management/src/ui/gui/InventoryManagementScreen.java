package ui.gui;

import inventory.MeasurementUnit;
import store.BackOffice;
import store.BackOffice.StockView;
import store.BackOffice.SupplierView;
import store.StaffSession;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static store.BackOffice.unitLabel;

/** Stock items and deliveries. Quantities are in grams, millilitres or pieces. */
public class InventoryManagementScreen extends BackOfficeScreen {
    private final BackOffice office;
    private final Supplier<StaffSession> session;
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

    InventoryManagementScreen(BackOffice office, Supplier<StaffSession> session) {
        this.office = office;
        this.session = session;
        unit.setRenderer((list, value, index, selected, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(list, value == null ? "" : switch (value) {
                    case GRAM -> "Grams (beans, sugar)";
                    case MILLILITER -> "Millilitres (milk, syrup)";
                    default -> "Pieces (croissants, bottles)";
                }, index, selected, focus));

        JPanel list = section("Stock on hand");
        list.add(new JScrollPane(stockTable), BorderLayout.CENTER);
        list.add(new JLabel("Amounts are in grams (g), millilitres (ml) or pieces (pcs). Expired batches are not counted."),
                BorderLayout.SOUTH);

        JPanel side = new JPanel(new GridLayout(4, 1, 0, 12));
        side.setOpaque(false);
        JPanel delivery = section("Record a delivery");
        expiry.setToolTipText("YYYY-MM-DD, for example 2027-01-31");
        delivery.add(form("Supplier", supplier, "Invoice number", invoice, "Stock item", deliveryItem,
                "Quantity", quantity, "Cost of one unit", unitCost,
                "Expiry date (YYYY-MM-DD)", expiry), BorderLayout.CENTER);
        delivery.add(button("Receive delivery", this::receive), BorderLayout.SOUTH);
        deliveryItem.addActionListener(e -> describeUnit());
        JPanel create = section("New stock item");
        create.add(form("Name", itemName, "Counted in", unit, "Reorder at", reorder,
                "Order up to", target, "Expires", perishable), BorderLayout.CENTER);
        create.add(button("Add stock item", this::addItem), BorderLayout.SOUTH);
        JPanel suppliers = section("New supplier");
        suppliers.add(form("Company", supplierName, "Phone", supplierPhone), BorderLayout.CENTER);
        suppliers.add(button("Add supplier", this::addSupplier), BorderLayout.SOUTH);
        JPanel waste = section("Throw away stock");
        waste.add(form("Quantity (item above)", wasteQuantity, "Reason", wasteReason), BorderLayout.CENTER);
        waste.add(button("Record waste", this::recordWaste), BorderLayout.SOUTH);
        side.add(delivery);
        side.add(waste);
        side.add(suppliers);
        side.add(create);
        side.setPreferredSize(new Dimension(360, 0));

        add(list, BorderLayout.CENTER);
        add(side, BorderLayout.EAST);
    }

    @Override
    public void refresh() {
        Object picked = deliveryItem.getSelectedItem();
        shown.clear();
        shown.addAll(office.stock(session.get()));
        rows.setRowCount(0);
        deliveryItem.removeAllItems();
        for (StockView item : shown) {
            String label = " " + unitLabel(item.unit());
            rows.addRow(new Object[]{item.name(), item.onHand().toPlainString() + label,
                    item.reorderLevel().toPlainString() + label, item.targetLevel().toPlainString() + label,
                    item.perishable() ? "Yes" : "No", item.low() ? "Reorder" : "OK"});
            deliveryItem.addItem(item);
        }
        if (picked instanceof StockView view)
            shown.stream().filter(s -> s.id().equals(view.id())).findFirst().ifPresent(deliveryItem::setSelectedItem);
        Object pickedSupplier = supplier.getSelectedItem();
        supplier.removeAllItems();
        try {
            for (SupplierView view : office.suppliers(session.get())) if (view.active()) supplier.addItem(view);
        } catch (SecurityException notAllowed) {
            // Only staff who record purchases see suppliers.
        }
        if (pickedSupplier instanceof SupplierView view)
            for (int i = 0; i < supplier.getItemCount(); i++)
                if (supplier.getItemAt(i).id().equals(view.id())) supplier.setSelectedIndex(i);
        describeUnit();
    }

    private void addSupplier() {
        String name = supplierName.getText().strip();
        if (save(name + " added as a supplier.", () -> office.addSupplier(session.get(), name, "",
                supplierPhone.getText(), "", ""))) {
            supplierName.setText("");
            supplierPhone.setText("");
            for (int i = 0; i < supplier.getItemCount(); i++)
                if (supplier.getItemAt(i).name().equals(name)) supplier.setSelectedIndex(i);
        }
    }

    private void recordWaste() {
        StockView item = (StockView) deliveryItem.getSelectedItem();
        if (item == null) {
            report("Choose the stock item in the delivery form first.", true);
            return;
        }
        if (save("Recorded " + wasteQuantity.getText().strip() + " " + unitLabel(item.unit()) + " of "
                + item.name() + " as waste.", () -> office.recordWaste(session.get(), item.id(),
                decimal(wasteQuantity, "Quantity"), wasteReason.getText()))) {
            wasteQuantity.setText("");
            wasteReason.setText("");
        }
    }

    private void describeUnit() {
        StockView item = (StockView) deliveryItem.getSelectedItem();
        unitCost.setToolTipText(item == null ? null : "Price of one " + unitLabel(item.unit()));
        quantity.setToolTipText(item == null ? null : "In " + unitLabel(item.unit()));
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
        if (save("Received " + quantity.getText().strip() + " " + unitLabel(item.unit()) + " of " + item.name() + ".",
                () -> office.receiveStock(session.get(), from.id(), invoice.getText(), item.id(),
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
}
