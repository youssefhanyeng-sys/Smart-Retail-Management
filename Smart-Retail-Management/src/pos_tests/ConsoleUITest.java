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
            // The sample shop: a dine-in sale for a loyalty customer with a manager-approved
            // discount, the kitchen board, then a refund that restocks and reverses points.
            demo(root, "4|cashier|demo1234|1|1|2|1|1|no foam|1|4|1||5|y|7|Laila|1|2|4||1|200|manager|demo1234|0|0",
                    "Sample shop created", "Signed in as Karim Cashier", "Laila Regular | 01011112222",
                    "Manager 20 off", "needs a manager", "Discount: 20.00 EGP", "Total: 96.90 EGP",
                    "Change: 103.10 EGP");
            demo(root, "4|barista|demo1234|3|45|45|45|0|0",
                    "Ticket 45 | Order 48 | Laila Regular | Table 7 | waiting", "now preparing",
                    "now ready for pickup", "now handed over", "Kitchen queue empty");
            demo(root, "4|cashier|demo1234|4|48|76|1|n|Stale|y|cashier|demo1234|4|48|76|1|n|Stale|y|manager|demo1234|0|0",
                    "Refund due: 41.53 EGP by CASH", "A manager or owner must approve refunds", "Refunded 41.53 EGP");
            AppState sample = new FileDataStore(root.resolve("demo-data")).load();
            check(sample.getStockMovements().stream().anyMatch(m -> m.getType() == inventory.MovementType.RETURN),
                    "Refund restocked the croissant");
            check(sample.getLoyaltyMovements().getLast().getPointsChange() < 0, "Points reversed by refund");
            check(sample.validateReferences(), "Sample data consistent");
            String again = AppStartupTest.run(root, "0\n", 0, "Sample sign-ins", "--demo");
            check(!again.contains("Sample shop created"), "Sample data seeded only once");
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
        String output = AppStartupTest.run(root, script.replace('|', '\n') + "\n", 0, "Sample sign-ins", "--demo");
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

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError("FAIL: " + label);
    }
}
