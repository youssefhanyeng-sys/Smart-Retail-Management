package ui.gui;

import persistence.FileDataStore;
import persistence.StateCoordinator;
import ui.StoreSetup;

import javax.swing.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** The setup form names the field that is wrong and accepts 24:00 and single-digit hours. */
public final class SetupScreenTest {
    public static void main(String[] args) throws Exception {
        check(StoreSetup.parseTime(StoreSetup.Field.OPENING, " 2:00 ").equals(LocalTime.of(2, 0)), "H:mm");
        check(StoreSetup.parseTime(StoreSetup.Field.CLOSING, "24:00").equals(LocalTime.MIDNIGHT), "24:00");
        check(StoreSetup.parseTime(StoreSetup.Field.CLOSING, "23:59").equals(LocalTime.of(23, 59)), "23:59");
        for (String invalid : new String[]{"24:01", "25:00", "2:5", "noon", "", "-1:00", "12:60"}) {
            try {
                StoreSetup.parseTime(StoreSetup.Field.CLOSING, invalid);
                throw new AssertionError("Accepted " + invalid);
            } catch (StoreSetup.InvalidSetting expected) {
                check(expected.field() == StoreSetup.Field.CLOSING
                        && expected.getMessage().startsWith("Closing time:"), "Field named for " + invalid);
            }
        }

        Path root = Files.createTempDirectory("coffee-setup-form");
        try {
            FileDataStore store = new FileDataStore(root.resolve("shop"));
            StoreSetup setup = new StoreSetup(new StateCoordinator(store), true);
            List<String> messages = new ArrayList<>();
            CountDownLatch saved = new CountDownLatch(1);
            SwingUtilities.invokeAndWait(() -> {
                SetupScreen form = new SetupScreen(setup, saved::countDown);
                form.invalidSetting = messages::add;
                var shopEmail = java.util.Arrays.stream(form.getComponents())
                        .filter(JTextField.class::isInstance).map(JTextField.class::cast).toList().getLast();
                shopEmail.setText("draft@example.test");
                check(form.hasDraft(), "Shop details alone count as unsaved input");
                shopEmail.setText("");
                fill(form, "EGP", "8:00", "25:00", "14", "10", "3");
                check(messages.size() == 1 && messages.getFirst().startsWith("Closing time:"), "Closing named");
                fill(form, "EGP", "8:00", "24:00", "14", "abc", "3");
                check(messages.size() == 2 && messages.getLast().startsWith("Maximum cashier discount (%):"),
                        "Discount named");
                fill(form, "EGP", "2:00", "24:00", "14", "10", "3", "", "Bean Corner");
                check(messages.size() == 3 && messages.getLast().contains("shop name, address, phone and email"),
                        "Incomplete shop details refused: " + messages.getLast());
                fill(form, "EGP", "2:00", "24:00", "14", "10", "3", "", "Bean Corner", "5 Nile St", "0100 000",
                        "hi@bean.example");
                check(!shopEmail.isEnabled(), "Shop details locked during save");
            });
            check(saved.await(10, TimeUnit.SECONDS), "Valid hours not saved");
            var settings = store.load().getCoffeeShop().getSettings();
            check(settings.getOpeningTime().equals(LocalTime.of(2, 0))
                    && settings.getClosingTime().equals(LocalTime.MIDNIGHT), "Saved hours");
            check(StoreSetup.formatHours(settings).equals("02:00 to 24:00"), "Midnight shown as 24:00");
            check(store.load().getCoffeeShop().getName().equals("Bean Corner"), "Shop name saved at setup");
            System.out.println("Setup form checks passed");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void fill(SetupScreen form, String... values) {
        int index = 0;
        for (var component : form.getComponents()) {
            if (component instanceof JTextField field && index < values.length) field.setText(values[index++]);
        }
        for (var component : form.getComponents()) {
            if (component instanceof JButton button) button.doClick();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
