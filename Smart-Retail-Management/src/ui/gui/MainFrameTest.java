package ui.gui;

import inventory.MeasurementUnit;
import inventory.StockItem;
import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import product.Category;
import product.UnitProduct;
import ui.StoreSetup;

import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import static java.math.BigDecimal.*;

/** Desktop integration check with a real Swing peer and a disposable store. */
public class MainFrameTest {
    private static MainFrame frame;

    public static void main(String[] args) throws Exception {
        if (GraphicsEnvironment.isHeadless()) {
            System.out.println("Run MainFrameTest with a display to check the window");
            return;
        }
        Path root = Files.createTempDirectory("smart-coffee-window");
        try {
            FileDataStore store = new FileDataStore(root.resolve("shop"));
            StateCoordinator state = new StateCoordinator(store);
            StoreSetup setup = new StoreSetup(state, true);
            List<String> prompts = new ArrayList<>();
            AtomicBoolean accept = new AtomicBoolean();
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(setup, null, text -> {
                    prompts.add(text);
                    return accept.get();
                });
                frame.setAutoRequestFocus(false);
                frame.setLocation(-10000, -10000);
                frame.setVisible(true);
                check(visible("SETUP"), "First run");
                frame.showScreen("menu");
                check(visible("SETUP"), "Setup bypass");
                SetupScreen form = find(frame, SetupScreen.class).getFirst();
                String[] input = {"egp", "08:00", "22:00", "14", "10", "3", "Thank you"};
                int index = 0;
                for (var field : find(form, JTextField.class)) field.setText(input[index++]);
                frame.dispatchEvent(new WindowEvent(frame, WindowEvent.WINDOW_CLOSING));
                check(prompts.getFirst().contains("unsaved") && frame.isDisplayable(), "Draft lost");
                find(form, JButton.class).getFirst().doClick();
                check(form.isSaving(), "Save did not start");
                frame.closeApplication();
                check(prompts.size() == 1 && frame.isDisplayable(), "Close while saving");
            });
            await(() -> visible("HOME"), "Save did not open home");
            check(store.load().getVersion() == 1, "Store not saved");
            SwingUtilities.invokeAndWait(() -> {
                frame.showScreen("setup");
                frame.showScreen("POS");
                frame.showScreen("kitchen");
                frame.showScreen("receipts");
                frame.showScreen("customers");
                frame.showScreen("orders");
                frame.showScreen("returns");
                check(find(frame, ReturnManagementScreen.class).isEmpty(), "Returns registered on public window");
                check(find(frame, ReportsScreen.class).isEmpty(), "Reports registered on public window");
                check(find(frame, OrderManagementScreen.class).isEmpty(), "Orders registered on public window");
                check(find(frame, CustomerScreen.class).isEmpty(), "Customers registered on public window");
                check(find(frame, ReceiptScreen.class).isEmpty(), "Receipts registered on public window");
                // Staff screens exist on the store window but stay locked until someone signs in.
                check(!visible("KITCHEN") && !visible("POS") && !visible("RETURNS"), "Staff screen open without sign-in");
                frame.showScreen("does-not-exist");
                check(visible("HOME"), "Unauthorized navigation");
                click("Menu");
            });
            await(() -> menuContains("No matching"), "Empty menu");
            state.update(candidate -> {
                candidate.addCategory(new Category("c", "Snacks", ""));
                candidate.addStockItem(new StockItem("s", "Stock", MeasurementUnit.PIECE, ZERO, TEN, false));
                candidate.addProduct(new UnitProduct("1", "B", "Brownie", "", "c", TEN, null, "s"));
                return null;
            });
            SwingUtilities.invokeAndWait(() -> click("Show all"));
            await(() -> menuContains("Brownie"), "Menu refresh");
            SwingUtilities.invokeAndWait(() -> {
                JPanel menuPanel = card("MENU");
                find(menuPanel, JTextField.class).getFirst().setText("unknown");
                click("Search");
            });
            await(() -> menuContains("No matching"), "Search");
            SwingUtilities.invokeAndWait(() -> {
                click("Show all");
                click("Tables");
                check(visible("TABLES"), "Tables missing");
                check(find(card("TABLES"), JButton.class).stream()
                        .noneMatch(b -> "Open Table Camera".equals(b.getText())), "Public camera control");
                click("Home");
                check(visible("HOME"), "Home link");
                accept.set(true);
                click("Exit");
                check(!frame.isDisplayable() && prompts.size() == 2, "Exit failed");
            });
            StateCoordinator reopened = new StateCoordinator(store);
            StoreSetup existing = new StoreSetup(reopened, false);
            var settings = existing.currentSettings();
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(existing, settings);
                check(visible("HOME") && find(frame, SetupScreen.class).isEmpty(), "Unexpected setup");
                frame.dispose();
            });
            FileDataStore incomplete = new FileDataStore(root.resolve("incomplete"));
            incomplete.save(new AppState());
            StoreSetup missing = new StoreSetup(new StateCoordinator(incomplete), false);
            SwingUtilities.invokeAndWait(() -> {
                frame = new MainFrame(missing, null);
                frame.showScreen("setup");
                frame.showScreen("tables");
                check(visible("HOME"), "Incomplete store was opened");
            });
            System.out.println("Desktop window checks passed");
        } finally {
            SwingUtilities.invokeAndWait(() -> { if (frame != null) frame.dispose(); });
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static <T> List<T> find(Container root, Class<T> type) {
        List<T> matches = new ArrayList<>();
        for (Component child : root.getComponents()) {
            if (type.isInstance(child)) matches.add(type.cast(child));
            if (child instanceof Container nested) matches.addAll(find(nested, type));
        }
        return matches;
    }

    private static JPanel card(String name) {
        return find(frame, JPanel.class).stream().filter(p -> name.equals(p.getName())).findFirst().orElseThrow();
    }

    private static boolean visible(String name) { return card(name).isVisible(); }

    private static void click(String name) {
        find(frame, JButton.class).stream().filter(b -> name.equals(b.getText()) && b.isShowing())
                .findFirst().orElseThrow().doClick();
    }

    private static boolean menuContains(String text) {
        var model = find(card("MENU"), JList.class).getFirst().getModel();
        return model.getSize() == 1 && model.getElementAt(0).toString().contains(text);
    }

    private static void await(BooleanSupplier condition, String message) throws Exception {
        AtomicBoolean ready = new AtomicBoolean();
        for (int i = 0; i < 200; i++) {
            SwingUtilities.invokeAndWait(() -> ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            Thread.sleep(25);
        }
        throw new AssertionError(message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
