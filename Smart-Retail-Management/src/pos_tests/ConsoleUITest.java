package pos_tests;

import Setup.CoffeeShop;
import Setup.StoreSettings;
import persistence.AppState;
import persistence.FileDataStore;
import product.Category;
import product.UnitProduct;
import inventory.MeasurementUnit;
import inventory.StockItem;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Comparator;

import static java.math.BigDecimal.*;

/** Run the actual console with scripts and independent stores, including failure paths. */
public class ConsoleUITest {
    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("coffee-console-");
        try {
            demo(root, "4||Andrew|1|1|2|y|y|Hot|1|2|1||4|y|2|y|8|0|9|6|1|1|1|7|1|0",
                    "Extra shot", "Discount: 17.50", "Payment method: CARD", "beans: 960 g",
                    "cookies: 19 pcs", "Net: 157.50", "Cost of goods: 30.00",
                    "Ticket 1 -> PREPARING", "Ticket 1 -> READY", "Ticket 1 -> COMPLETED",
                    "Kitchen queue empty", "Receipt 1 | Order 1", "Receipt: 1");
            demo(root, "5|1|Andrew|01012345678|andrew@example.com|2|01012345678|2|110|"
                    + "10|1|1|1|Early|6|1|1|1|10|1|1|1|Cold|y|5|2|01012345678|"
                    + "10|1|1|2|Too many|9|10|1|1|1|Cold|y|5|3|Andrew|9|0",
                    "Andrew | 01012345678 | Points: 0", "Change: 10.00", "Points: 10",
                    "Complete delivery", "Refunded: 50.00", "Points: 5", "Return exceeds",
                    "Net: 50.00", "Points: 0", "Net: 0.00");
            demo(root, "1|Guest|1|2|1|Guest|1|2.001|1|Guest|101|4||Guest|0|"
                    + "4||Guest|1|2|1||4|n|3|n|0|9|8|0|0",
                    "Payment declined", "whole numbers", "Insufficient stock", "Payment declined",
                    "Orders: 0", "beans: 1000 g");
            demo(root, "4||Guest|1|2|1||4|y|2|n|4|n|1|25|9|0",
                    "Total: 22.50", "Basket kept", "Total: 25.00", "Orders: 1", "Net: 25.00");
            demo(root, "4||Guest|1|2|3||2|1|2|1|2|1||3|2|4|n|3|y|6|8|1|cookies|4|9|0",
                    "Subtotal: 50", "Payment method: DIGITAL_WALLET", "Kitchen queue empty",
                    "cookies: 18 pcs", "cookies: 22 pcs", "Net: 50.00");
            demo(root, "8|2|1|1|Guest|1|9|8|2|1|1|Guest|1|50|9|0",
                    "Orders: 0", "Receipt: 1", "Net: 50.00");
            demo(root, "2|01011111111|7|42|4||Someone|1|1", "No active customer", "Unknown receipt", "Demo ended");
            if (Files.exists(root.resolve("data"))) throw new AssertionError("Demo touched live data");
            publicMenu(root);
            System.out.println("Console workflows passed");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void demo(Path root, String script, String... expected) throws Exception {
        String output = AppStartupTest.run(root, script.replace('|', '\n') + "\n", 0, "Training only", "--demo");
        int position = 0;
        for (String value : expected) {
            int next = output.indexOf(value, position);
            if (next < 0) throw new AssertionError("Missing " + value + "\n" + output);
            position = next + value.length();
        }
    }

    private static void publicMenu(Path root) throws Exception {
        FileDataStore store = new FileDataStore(root.resolve("data"));
        AppState state = new AppState();
        CoffeeShop coffeeShop = new CoffeeShop();
        coffeeShop.setSettings(new StoreSettings("EGP", LocalTime.NOON, LocalTime.MIDNIGHT,
                ZERO, ZERO, 3, "", false));
        state.setCoffeeShop(coffeeShop);
        state.addCategory(new Category("c", "Snacks", ""));
        state.addStockItem(new StockItem("s", "Private stock", MeasurementUnit.PIECE, ZERO, TEN, false));
        state.addProduct(new UnitProduct("1", "B", "Brownie", "", "c", TEN, null, "s"));
        var hidden = new UnitProduct("2", "H", "Hidden", "", "c", ONE, null, "s");
        hidden.setAvailability(false);
        state.addProduct(hidden);
        store.save(state);
        String output = AppStartupTest.run(root, "1\n2\nBROWN\n2\ncoffee\n9\n0\n", 0, "Brownie", "--console");
        if (output.contains("Hidden") || output.contains("Private stock") || output.contains("Sales:")
                || !output.contains("No matching") || output.split("Brownie").length != 3
                || store.load().getVersion() != 0) throw new AssertionError(output);
    }
}
