package pos_tests;

import Setup.StoreSettings;
import order.OrderStatus;
import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import store.LiveStoreTest;
import transaction.returns.Return;
import ui.StoreSetup;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.Comparator;

/** Runs the real console against saved stores: setup hours, first owner, sale, kitchen and refund. */
public class StaffConsoleTest {
    private static final String SECRET = "console-test-secret";

    public static void main(String[] args) throws Exception {
        Path root = Files.createTempDirectory("coffee staff console ");
        try {
            setupHours(root);
            firstOwner(root);
            shift(root);
            backOffice(root);
            System.out.println("Staff console checks passed");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    /** 24:00 and single-digit hours are accepted; a bad time names its field. */
    private static void setupHours(Path root) throws Exception {
        Path data = root.resolve("hours");
        String bad = "y|EGP|8:00|25:00|14|10|5||n|";
        String good = "y|EGP|8:00|24:00|14|10|5|Welcome|n|y|0|";
        expect(run(root, bad + good, "--console", "--data-dir", data.toString()),
                "Closing time: use a 24-hour time", "Store settings saved", "Store loaded | EGP | 08:00 to 24:00",
                "Choose 4 to create the owner account");
        StoreSettings saved = new FileDataStore(data).load().getCoffeeShop().getSettings();
        check(saved.getOpeningTime().equals(LocalTime.of(8, 0)) && saved.getClosingTime().equals(LocalTime.MIDNIGHT),
                "Hours saved as 08:00 and midnight");
        expect(run(root, "y|EGP|24:00|23:00|14|10|5||n|n|", "--console", "--data-dir", root.resolve("other").toString()),
                "Opening time: 24:00 is only valid as a closing time");
        expect(run(root, "y|EGP|8:00|23:00|140|10|5||n|n|", "--console", "--data-dir", root.resolve("other").toString()),
                "Tax (%): enter a number from 0 to 100");
        expect(run(root, "y|EGPX|8:00|23:00|14|10|5||n|n|", "--console", "--data-dir", root.resolve("other").toString()),
                "Currency code: use a 3-letter currency code");
        expect(run(root, "y|EGP|8:00|23:00|14|10|soon||n|n|", "--console", "--data-dir", root.resolve("other").toString()),
                "Expiry warning days: enter a whole number");
    }

    private static void firstOwner(Path root) throws Exception {
        Path data = root.resolve("owner");
        configure(data);
        String script = "4|Store Owner|010|owner@example.test|owner|" + SECRET + "|mismatch|y|"
                + "Store Owner|010|owner@example.test|owner|" + SECRET + "|" + SECRET + "|"
                + "4|owner|wrong|4|owner|" + SECRET + "|1|1|0|0|0|";
        expect(run(root, script, "--console", "--data-dir", data.toString()),
                "Choose 4 to create the owner account", "do not match", "Owner account created",
                "4 Staff sign in", "Sign-in failed", "Signed in as Store Owner (Owner)",
                "1 New sale | 2 Receipts | 3 Kitchen queue | 4 Refund", "The menu is empty", "Signed out");
    }

    private static void shift(Path root) throws Exception {
        Path data = root.resolve("shop");
        StateCoordinator state = configure(data);
        LiveStoreTest.seed(state, SECRET);
        String sale = "4|cashier|" + SECRET + "|"
                + "1|1|1|2|y|2|Oat milk|1|2|1||4|Mona|1|10|4|Mona|1|200|"
                + "3|1|0|";
        String kitchen = "4|barista|" + SECRET + "|1|3|1|1|0|0|";
        String handOver = "4|cashier|" + SECRET + "|3|1|"
                + "4|1|2|1|n|Stale|y|manager|" + SECRET + "|0|0|";
        String output = run(root, sale + kitchen + handOver, "--console", "--data-dir", data.toString());
        expect(output, "Signed in as Till Cashier (Cashier)", "2 x Coffee Large + 1 Extra shot (Oat milk) | 150.00 EGP",
                "Total 199.50 EGP", "Not enough cash", "Total: 199.50 EGP", "Change: 0.50 EGP",
                "Ticket 1 | Order 1 | Mona | waiting", "Your role cannot do that", "Signed out",
                "Signed in as Bar Barista (Barista)", "Select a listed option", "Ticket 1 is now preparing",
                "Ticket 1 is now ready for pickup", "Signed in as Till Cashier", "Ticket 1 is now handed over",
                "Kitchen queue empty", "Line 2 | Cookie | sold 1 | refunded 0", "Refund due: 28.50 EGP by CASH",
                "Refunded 28.50 EGP");
        AppState saved = new FileDataStore(data).load();
        check(saved.getReceipts().size() == 1 && saved.getOrders().getFirst().getStatus() == OrderStatus.COMPLETED,
                "Sale and hand-over saved");
        check(saved.getTransactions().stream().filter(t -> t instanceof Return)
                .anyMatch(t -> t.getTotal().compareTo(new BigDecimal("28.50")) == 0), "Refund saved");
    }

    /** The owner sets up the shop, stock, menu and a cashier from the console; the cashier sells. */
    private static void backOffice(Path root) throws Exception {
        Path data = root.resolve("office");
        StateCoordinator state = configure(data);
        new StoreSetup(state, false).liveStore().createOwner("Nour Owner", "010", "nour@example.test", "nour",
                SECRET.toCharArray());
        String owner = "4|nour|" + SECRET + "|"
                + "7|y|Bean There|1 Nile St|0100 000|hi@bean.test|"
                + "6|2|3|1|Coffee beans|200|2000|n|4|10|Bean Co||0100|||4|1|INV-1|1|1000|0.8||"
                + "3|3|Croissants|2|20|y|4|1|INV-2|2|10|12||4|1|INV-2|2|10|12|2099-01-01||"
                + "5|3|Croissant|40|1|6|1|Espresso|2|Single|40|1|18|n|n|0|"
                + "5|1|3|Lina Cashier|013|lina@example.test|lina|" + SECRET + "|" + SECRET + "|0|0|";
        String cashier = "4|lina|" + SECRET + "|1|1|1|1||4||1|100|5|0|0|";
        String output = run(root, owner + cashier, "--console", "--data-dir", data.toString());
        expect(output, "Signed in as Nour Owner (Owner)", "5 Staff | 6 Menu and stock | 7 Shop details",
                "No shop details yet", "Shop details saved", "Categories: none yet",
                "Added Hot drinks, Cold drinks, Pastries, Packaged goods", "Added Coffee beans (g)",
                "Add a supplier first", "Added supplier Bean Co", "Received 1000 g of Coffee beans", "Added Croissants (pcs)", "Expiry date: Croissants is perishable",
                "Received 10 pcs of Croissants", "Added Pastries | Croissant | 40.00 EGP",
                "Added Hot drinks | Espresso | Single 40.00 EGP", "Menu | Hot drinks | Espresso",
                "Added Lina Cashier (Cashier). They sign in as lina", "Signed in as Lina Cashier (Cashier)",
                "1 New sale | 2 Receipts | 3 Kitchen queue | 4 Refund | 9 My shift | 0 Sign out", "Bean There",
                "Total: 45.60 EGP", "Select a listed option");
        AppState saved = new FileDataStore(data).load();
        check(saved.getProducts().size() == 2 && saved.getEmployees().size() == 2
                && saved.getCoffeeShop().getName().equals("Bean There") && saved.getReceipts().size() == 1,
                "Back office work saved");
    }

    private static StateCoordinator configure(Path data) throws Exception {
        StateCoordinator state = new StateCoordinator(new FileDataStore(data));
        new StoreSetup(state, true).save(StoreSetup.parse("EGP", "7:00", "24:00", "14", "10", "2", "", false));
        return state;
    }

    private static String run(Path root, String script, String... args) throws Exception {
        return AppStartupTest.run(root, script.replace('|', '\n'), 0, "Smart Coffee", args);
    }

    private static void expect(String output, String... values) {
        int position = 0;
        for (String value : values) {
            int next = output.indexOf(value, position);
            if (next < 0) throw new AssertionError("Missing \"" + value + "\" after position " + position + "\n" + output);
            position = next + value.length();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
