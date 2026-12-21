package ui.gui;

import inventory.MeasurementUnit;
import store.BackOffice;
import store.BackOffice.CategoryView;
import store.BackOffice.Ingredient;
import store.BackOffice.ProductView;
import store.BackOffice.Size;
import store.BackOffice.SizeView;
import store.BackOffice.StockView;
import store.StaffSession;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/** The menu: categories, items sold by the piece and drinks with a recipe for each size. */
public class ProductManagementScreen extends BackOfficeScreen {
    private final BackOffice office;
    private final Supplier<StaffSession> session;
    private final Supplier<String> currency;
    private final DefaultTableModel rows = readOnly("Category", "Item", "Type", "Price", "Takes stock from", "On till");
    final JTable menuTable = table(rows);
    private final List<ProductView> shown = new ArrayList<>();

    final JComboBox<SizeView> priceSize = new JComboBox<>();
    final JTextField newPrice = new JTextField(7);
    final JButton changePrice = button("Change price", this::changePrice);
    final JButton editProduct = button("Edit", this::editSelectedProduct);
    final JButton toggle = button("Hide from till", this::toggle);
    final JButton remove = button("Remove from menu", this::remove);

    final JComboBox<CategoryView> drinkCategory = new JComboBox<>();
    final JTextField drinkName = new JTextField(14);
    final JTextField minutes = new JTextField("3", 14);
    final DefaultTableModel recipe = new DefaultTableModel(new String[]{"Size", "Price", "Ingredient", "Amount"}, 0);
    final JTable recipeTable = new JTable(recipe);
    private final JComboBox<StockView> ingredientChoice = new JComboBox<>();

    final JComboBox<CategoryView> itemCategory = new JComboBox<>();
    final JTextField itemName = new JTextField(14);
    final JTextField itemPrice = new JTextField(14);
    final JComboBox<StockView> itemStock = new JComboBox<>();

    final JTextField categoryName = new JTextField(14);
    private final DefaultListModel<CategoryView> categoryRows = new DefaultListModel<>();
    final JTabbedPane forms = new JTabbedPane();

    ProductManagementScreen(BackOffice office, Supplier<StaffSession> session, Supplier<String> currency) {
        this.office = office;
        this.session = session;
        this.currency = currency;

        JPanel list = section("Menu");
        menuTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) fillSelection();
        });
        int[] widths = {90, 130, 50, 210, 120, 60};
        for (int i = 0; i < widths.length; i++) menuTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        list.add(new JScrollPane(menuTable), BorderLayout.CENTER);
        JPanel selected = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        selected.setOpaque(false);
        selected.add(new JLabel("Selected:"));
        priceSize.setRenderer((l, value, index, isSelected, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(l, value == null ? "" : value.name(), index, isSelected, focus));
        priceSize.getAccessibleContext().setAccessibleName("Size");
        newPrice.getAccessibleContext().setAccessibleName("New price");
        selected.add(priceSize);
        selected.add(newPrice);
        selected.add(changePrice);
        selected.add(editProduct);
        selected.add(toggle);
        selected.add(remove);
        list.add(selected, BorderLayout.SOUTH);

        forms.addTab("Drink", drinkForm());
        forms.addTab("Item", itemForm());
        forms.addTab("Categories", categoryForm());
        JPanel side = section(null);
        side.add(forms, BorderLayout.CENTER);
        side.setPreferredSize(new Dimension(390, 0));

        add(list, BorderLayout.CENTER);
        add(side, BorderLayout.EAST);
        fillSelection();
    }

    private JPanel drinkForm() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        panel.add(form("Category", drinkCategory, "Name", drinkName, "Preparation minutes", minutes),
                BorderLayout.NORTH);
        recipeTable.setRowHeight(26);
        recipeTable.getTableHeader().setReorderingAllowed(false);
        recipeTable.putClientProperty("terminateEditOnFocusLost", true);
        recipeTable.getColumnModel().getColumn(2).setCellEditor(new DefaultCellEditor(ingredientChoice));
        recipeTable.getColumnModel().getColumn(2).setPreferredWidth(140);
        JPanel middle = new JPanel(new BorderLayout(0, 4));
        middle.setOpaque(false);
        middle.add(note("One row per ingredient. Repeat the size and price on each row of that size. "
                + "Amounts are in the ingredient's unit (g, ml or pcs).", 300), BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(recipeTable);
        scroll.setPreferredSize(new Dimension(340, 150));
        middle.add(scroll, BorderLayout.CENTER);
        panel.add(middle, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new GridLayout(1, 3, 6, 0));
        buttons.setOpaque(false);
        buttons.add(button("Add row", this::addRecipeRow));
        buttons.add(button("Remove row", () -> {
            int row = recipeTable.getSelectedRow();
            if (row >= 0) recipe.removeRow(row);
        }));
        buttons.add(button("Add drink", this::addDrink));
        panel.add(buttons, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel itemForm() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        panel.add(form("Category", itemCategory, "Name", itemName, "Price", itemPrice,
                "Each sale takes 1 piece of", itemStock), BorderLayout.NORTH);
        panel.add(note("For ready-made items such as pastries or bottled drinks. "
                + "Add the stock item (counted in pieces) on the Stock screen first.", 300), BorderLayout.CENTER);
        panel.add(button("Add item", this::addItem), BorderLayout.SOUTH);
        return panel;
    }

    private JPanel categoryForm() {
        JPanel panel = new JPanel(new BorderLayout(0, 8));
        panel.setOpaque(false);
        JList<CategoryView> categories = new JList<>(categoryRows);
        categories.setCellRenderer((l, value, index, isSelected, focus) -> new DefaultListCellRenderer()
                .getListCellRendererComponent(l, value.name() + "  (" + value.products() + " items)", index,
                        isSelected, focus));
        panel.add(new JScrollPane(categories), BorderLayout.CENTER);
        JPanel add = new JPanel(new GridLayout(0, 1, 0, 6));
        add.setOpaque(false);
        add.add(form("New category", categoryName));
        add.add(button("Add category", this::addCategory));
        add.add(button("Rename selected category", () -> {
            CategoryView picked = categories.getSelectedValue();
            if (picked == null) {
                report("Select a category in the list first.", true);
                return;
            }
            String next = JOptionPane.showInputDialog(this, "New name for \"" + picked.name() + "\":",
                    "Rename category", JOptionPane.PLAIN_MESSAGE);
            if (next != null && !next.isBlank()) {
                save("Renamed category to " + next.strip() + ".",
                        () -> office.renameCategory(session.get(), picked.id(), next));
            }
        }));
        add.add(button("Add starter categories", () -> {
            var added = new java.util.concurrent.atomic.AtomicReference<List<String>>(List.of());
            if (save("", () -> added.set(office.addStarterCategories(session.get()))))
                report(added.get().isEmpty() ? "The starter categories are already there."
                        : "Added " + String.join(", ", added.get()) + ".", false);
        }));
        panel.add(add, BorderLayout.SOUTH);
        return panel;
    }

    @Override
    public void refresh() {
        StaffSession current = session.get();
        String selectedId = selectedId();
        shown.clear();
        shown.addAll(office.products(current));
        menuTable.getColumnModel().getColumn(3).setHeaderValue("Price (" + currency.get() + ")");
        menuTable.getTableHeader().repaint();
        rows.setRowCount(0);
        for (ProductView item : shown) {
            String price = item.sizes().isEmpty() ? amount(item.price()) : String.join(", ", item.sizes().stream()
                    .map(s -> s.name() + " " + amount(s.price())).toList());
            rows.addRow(new Object[]{item.category(), item.name(), item.drink() ? "Drink" : "Item", price,
                    item.drink() ? "Recipe" : item.stockName(), item.available() ? "Yes" : "Hidden"});
        }
        if (selectedId != null) select(selectedId);

        List<CategoryView> categories = office.categories(current);
        categoryRows.clear();
        categories.forEach(categoryRows::addElement);
        for (JComboBox<CategoryView> box : List.of(drinkCategory, itemCategory)) {
            CategoryView picked = (CategoryView) box.getSelectedItem();
            box.removeAllItems();
            categories.forEach(box::addItem);
            if (picked != null) categories.stream().filter(c -> c.id().equals(picked.id())).findFirst()
                    .ifPresent(box::setSelectedItem);
        }
        List<StockView> stock = office.stock(current);
        ingredientChoice.removeAllItems();
        stock.forEach(ingredientChoice::addItem);
        StockView pickedStock = (StockView) itemStock.getSelectedItem();
        itemStock.removeAllItems();
        stock.stream().filter(s -> s.unit() == MeasurementUnit.PIECE).forEach(itemStock::addItem);
        if (pickedStock != null) stock.stream().filter(s -> s.id().equals(pickedStock.id())).findFirst()
                .ifPresent(itemStock::setSelectedItem);
        if (categories.isEmpty()) {
            forms.setSelectedIndex(2);
            report("Start by adding categories, for example the starter categories.", false);
        }
    }

    private String selectedId() {
        int row = menuTable.getSelectedRow();
        return row < 0 ? null : shown.get(menuTable.convertRowIndexToModel(row)).id();
    }

    private void editSelectedProduct() {
        ProductView product = selected();
        if (product == null) {
            report("Select a menu item in the table first.", true);
            return;
        }
        JTextField nameField = new JTextField(product.name(), 18);
        JComboBox<CategoryView> catBox = new JComboBox<>();
        for (int i = 0; i < categoryRows.size(); i++) {
            CategoryView c = categoryRows.getElementAt(i);
            catBox.addItem(c);
            if (c.name().equals(product.category())) catBox.setSelectedItem(c);
        }
        JPanel panel = form("Name", nameField, "Category", catBox);
        if (JOptionPane.showConfirmDialog(this, panel, "Edit menu item",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) == JOptionPane.OK_OPTION) {
            CategoryView chosen = (CategoryView) catBox.getSelectedItem();
            if (chosen == null) {
                report("Choose a category first.", true);
                return;
            }
            save("Updated " + nameField.getText().strip() + ".",
                    () -> office.updateProduct(session.get(), product.id(), nameField.getText(), chosen.id()));
        }
    }

    private ProductView selected() {
        int row = menuTable.getSelectedRow();
        return row < 0 ? null : shown.get(menuTable.convertRowIndexToModel(row));
    }

    void select(String productId) {
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).id().equals(productId)) {
                int row = menuTable.convertRowIndexToView(i);
                menuTable.setRowSelectionInterval(row, row);
                return;
            }
        }
        menuTable.clearSelection();
    }

    void selectName(String name) {
        shown.stream().filter(p -> p.name().equals(name)).findFirst()
                .ifPresentOrElse(p -> select(p.id()), () -> { throw new IllegalArgumentException(name); });
    }

    private void fillSelection() {
        ProductView item = selected();
        priceSize.removeAllItems();
        if (item != null) {
            if (item.sizes().isEmpty()) priceSize.addItem(new SizeView("Price", item.price()));
            else item.sizes().forEach(priceSize::addItem);
            newPrice.setText(item.price().toPlainString());
            toggle.setText(item.available() ? "Hide from till" : "Show on till");
        }
        priceSize.setVisible(item != null && item.sizes().size() > 1);
        for (JComponent control : List.of(newPrice, changePrice, toggle, remove)) control.setEnabled(item != null);
    }

    private void changePrice() {
        ProductView item = selected();
        if (item == null) return;
        SizeView size = (SizeView) priceSize.getSelectedItem();
        String sizeName = item.sizes().size() > 1 && size != null ? size.name() : null;
        save("New price saved for " + item.name() + (sizeName == null ? "" : " " + sizeName) + ".",
                () -> office.setPrice(session.get(), item.id(), sizeName, decimal(newPrice, "New price")));
    }

    private void toggle() {
        ProductView item = selected();
        if (item == null) return;
        save(item.name() + (item.available() ? " is hidden from the till." : " is back on the till."),
                () -> office.setAvailable(session.get(), item.id(), !item.available()));
    }

    private void remove() {
        ProductView item = selected();
        if (item == null || !confirm.test("Remove " + item.name() + " from the menu? Old receipts keep it.")) return;
        save(item.name() + " was removed from the menu.", () -> office.removeProduct(session.get(), item.id()));
    }

    private void addCategory() {
        String name = categoryName.getText().strip();
        if (save("Added category " + name + ".", () -> office.addCategory(session.get(), categoryName.getText())))
            categoryName.setText("");
    }

    private void addItem() {
        CategoryView category = (CategoryView) itemCategory.getSelectedItem();
        StockView stock = (StockView) itemStock.getSelectedItem();
        String name = itemName.getText().strip();
        if (save("Added " + name + " to the menu.", () -> office.addItem(session.get(), itemName.getText(),
                category == null ? null : category.id(), decimal(itemPrice, "Price"), stock == null ? null : stock.id()))) {
            itemName.setText("");
            itemPrice.setText("");
        }
    }

    void addRecipeRow() {
        String size = "";
        Object price = "";
        int last = recipe.getRowCount() - 1;
        if (last >= 0) {
            size = String.valueOf(recipe.getValueAt(last, 0));
            price = recipe.getValueAt(last, 1);
        }
        recipe.addRow(new Object[]{size, price, ingredientChoice.getItemCount() > 0 ? ingredientChoice.getItemAt(0) : null, ""});
    }

    /** Fills one recipe row, as typed into the table. */
    void setRecipeRow(int row, String size, String price, String ingredientName, String amount) {
        while (recipe.getRowCount() <= row) recipe.addRow(new Object[]{"", "", null, ""});
        StockView ingredient = null;
        for (int i = 0; i < ingredientChoice.getItemCount(); i++)
            if (ingredientChoice.getItemAt(i).name().equals(ingredientName)) ingredient = ingredientChoice.getItemAt(i);
        recipe.setValueAt(size, row, 0);
        recipe.setValueAt(price, row, 1);
        recipe.setValueAt(ingredient, row, 2);
        recipe.setValueAt(amount, row, 3);
    }

    private void addDrink() {
        if (recipeTable.isEditing()) recipeTable.getCellEditor().stopCellEditing();
        CategoryView category = (CategoryView) drinkCategory.getSelectedItem();
        String name = drinkName.getText().strip();
        if (save("Added " + name + " to the menu.", () -> office.addDrink(session.get(), drinkName.getText(),
                category == null ? null : category.id(), minutes(), sizes()))) {
            drinkName.setText("");
            recipe.setRowCount(0);
        }
    }

    private int minutes() {
        try {
            return Integer.parseInt(minutes.getText().strip());
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Preparation minutes: enter a whole number.");
        }
    }

    /** Groups the recipe rows by size, in the order the sizes first appear. */
    private List<Size> sizes() {
        Map<String, String> names = new LinkedHashMap<>();
        Map<String, BigDecimal> prices = new LinkedHashMap<>();
        Map<String, List<Ingredient>> recipes = new LinkedHashMap<>();
        for (int row = 0; row < recipe.getRowCount(); row++) {
            String size = text(recipe.getValueAt(row, 0));
            if (size.isEmpty()) throw new IllegalArgumentException("Row " + (row + 1) + ": enter the size name.");
            String key = size.toLowerCase(Locale.ROOT);
            BigDecimal price = number(recipe.getValueAt(row, 1), "Row " + (row + 1) + " price");
            BigDecimal previous = prices.putIfAbsent(key, price);
            if (previous != null && previous.compareTo(price) != 0)
                throw new IllegalArgumentException(size + ": every row of one size needs the same price.");
            names.putIfAbsent(key, size);
            if (!(recipe.getValueAt(row, 2) instanceof StockView ingredient))
                throw new IllegalArgumentException("Row " + (row + 1) + ": choose an ingredient.");
            recipes.computeIfAbsent(key, k -> new ArrayList<>()).add(new Ingredient(ingredient.id(),
                    number(recipe.getValueAt(row, 3), "Row " + (row + 1) + " amount")));
        }
        List<Size> sizes = new ArrayList<>();
        names.forEach((key, size) -> sizes.add(new Size(size, prices.get(key), recipes.get(key))));
        return sizes;
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString().strip();
    }

    private static BigDecimal number(Object value, String label) {
        try {
            return new BigDecimal(text(value));
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException(label + ": enter a number.");
        }
    }

    private static String amount(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
