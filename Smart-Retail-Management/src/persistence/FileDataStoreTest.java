package persistence;

import Setup.CoffeeShop;
import Setup.StoreSettings;
import Shifts.AuditLog;
import Shifts.Shift;
import customer_loyalty.Customer;
import inventory.MeasurementUnit;
import inventory.MovementType;
import inventory.StockBatch;
import inventory.StockMovement;
import order.OrderStatus;
import payment.CashPayment;
import product.MenuItem;
import product.UnitProduct;
import product.WeightedProduct;
import supplier.Supplier;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import util.IdGenerator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.*;
import java.util.Comparator;
import java.util.List;

import static java.math.BigDecimal.*;

public class FileDataStoreTest {
    private static final String FOOTER = "شكراً ☕\nVisit again!";
    private static final String NOTES = "Bean, \"dark\"\r\nsecond line";

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("coffee-store-test-");
        try {
            roundTrip(root.resolve("shop"));
            FileDataStore demo = new FileDataStore(root.resolve("demo"));
            check(demo.saveIfAbsent(fixture()), "First demo publication");
            AppState later = new AppState();
            later.incrementVersion();
            check(!demo.saveIfAbsent(later) && !demo.load().getReceipts().isEmpty(),
                    "A later demo launch must preserve the published shop");
            failedPublication(root.resolve("failure"));
            invalidFiles(root.resolve("invalid"));
            System.out.println("FileDataStore checks passed");
        } finally {
            List<Path> files;
            try (var paths = Files.walk(root)) {
                files = paths.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path file : files) Files.delete(file);
        }
    }

    private static AppState fixture() {
        AppState state = AppStateSnapshotTest.historicalFixture();
        CoffeeShop shop = new CoffeeShop();
        shop.setSettings(new StoreSettings("EGP", LocalTime.of(18, 0), LocalTime.of(2, 0),
                new BigDecimal("0.1400"), new BigDecimal("0.05"), 7, FOOTER, true));
        state.setCoffeeShop(shop);
        LocalDate date = LocalDate.of(2025, 1, 1);
        state.addSupplier(new Supplier("SUP", "Coffee", "", null, "", "", NOTES));
        state.addProduct(new WeightedProduct("W", "KG", "Beans", "\\N", "C",
                new BigDecimal("145.9000"), null, "S", MeasurementUnit.KILOGRAM));
        state.addProduct(new UnitProduct("U", "CUP", "Mug", "", "C", TEN, "", null));
        StockBatch batch = new StockBatch("B", "S", null, TEN, new BigDecimal("0.370"), date, null);
        batch.deduct(ONE);
        state.addBatch(batch);
        state.addStockMovement(new StockMovement("1", "B", "1", "1", "1", MovementType.SALE,
                ONE.negate(), batch.getUnitCost(), date.atStartOfDay(), "Use"));
        state.addTransaction(new Return(2, 1, date.atTime(10, 0), 1, 2, "Damaged", 1,
                List.of(new ReturnItem(1, ONE, TEN, ZERO, false)), new CashPayment(TEN).refund(TEN, "ref")));
        state.addShift(new Shift());
        state.addAuditLog(new AuditLog());
        state.nextOrderNumber("2025-01-01");
        state.nextReceiptNumber("2025-01-01");
        state.nextId(IdGenerator.Category.CUSTOMER);
        return state;
    }

    private static void roundTrip(Path root) throws IOException {
        FileDataStore store = new FileDataStore(root);
        check(!store.exists(), "Fresh store");
        reject(store::load, "Missing publication");
        AppState source = fixture();
        store.save(source);
        check(store.exists() && store.validateFiles(root.resolve("snapshots/0")), "Published files");
        FileDataStore restarted = new FileDataStore(root);
        AppState loaded = restarted.load();
        check(loaded.validateReferences() && loaded.getVersion() == 0, "Fresh store instance reconstructed");
        var settings = loaded.getCoffeeShop().getSettings();
        check(settings.getReceiptFooter().equals(FOOTER) && settings.getTaxRate().equals(new BigDecimal("0.1400")),
                "UTF-8 settings, exact decimal scale");
        check(loaded.getSuppliers().get(0).getNotes().equals(NOTES), "Multiline CSV");
        check(loaded.getProducts().get(1) instanceof WeightedProduct beans
                && beans.getDescription().equals("\\N") && beans.getImagePath() == null
                && beans.getBasePrice().equals(new BigDecimal("145.9000")), "Weighted product and literal null marker");
        check(loaded.getProducts().get(2).getImagePath().equals(""), "Empty string survives");
        check(loaded.getBatches().get(0).getRemainingQuantity().compareTo(new BigDecimal("9")) == 0, "Stock balance");
        var before = source.getOrders().get(0);
        var after = loaded.getOrders().get(0);
        check(after.getStatus() == OrderStatus.COMPLETED && after.getPaidAt().equals(before.getPaidAt())
                && after.getCompletedAt().equals(before.getCompletedAt()) && after.getCreatedAt().equals(before.getCreatedAt()),
                "No replay of checkout");
        var line = after.getItems().get(0);
        MenuItem menu = (MenuItem) loaded.getProducts().get(0);
        check(line.getProduct() == menu && line.getSelectedVariant() == menu.findVariant("V")
                && !line.getSelectedVariant().isAvailable() && line.getOptions().get(0).getOption()
                == menu.getOptionGroups().get(0).getOptions().get(0), "Retired variant and option links");
        check(after.calculateTotal().compareTo(TEN) == 0, "Historical price preserved");
        check(loaded.getTransactions().get(0) instanceof Sale && loaded.getTransactions().get(1) instanceof Return,
                "Transaction types");
        check(loaded.getReceipts().get(0).formatReceipt().equals(source.getReceipts().get(0).formatReceipt()),
                "Exact receipt");
        check(loaded.getKitchenTickets().get(0).getReadyAt().equals(source.getKitchenTickets().get(0).getReadyAt()),
                "Kitchen time");
        check(loaded.getLoyaltyAccounts().get(0).getPointsBalance() == 5, "Loyalty balance");
        check(loaded.nextId(IdGenerator.Category.CUSTOMER) == 303
                && loaded.nextOrderNumber("2025-01-01") == 2 && loaded.nextReceiptNumber("2025-01-01") == 2,
                "Counter continuity");
        reject(() -> restarted.save(loaded), "Stale version");
        loaded.incrementVersion();
        loaded.getSuppliers().get(0).setNotes("Second");
        restarted.save(loaded);
        check(restarted.load().getVersion() == 1, "New version published");
        check(restarted.getBackupManager().listBackups().size() == 1, "Previous version backed up");
        loaded.incrementVersion();
        restarted.save(loaded);
        Path pointer = root.resolve("current_snapshot.properties");
        String published = Files.readString(pointer);
        Files.writeString(root.resolve("snapshots/2/orders.csv"), "broken");
        reject(restarted::load, "Checksum corruption");
        try {
            restarted.exists();
            throw new AssertionError("Corrupt store treated as fresh");
        } catch (UncheckedIOException expected) {
            // The DataStore interface does not declare a checked exception on exists().
        }
        check(restarted.recoverLastValidSnapshot().getVersion() == 1, "Latest valid backup");
        var backups = restarted.getBackupManager().listBackups();
        Files.delete(backups.get(1).resolve("products.csv"));
        check(restarted.recoverLastValidSnapshot().getVersion() == 0, "Skip broken backup");
        check(published.equals(Files.readString(pointer)), "Recovery requires separate publication");
    }

    private static void failedPublication(Path root) throws IOException {
        FileDataStore store = new FileDataStore(root);
        AppState first = new AppState();
        store.save(first);
        AppState next = store.load();
        next.incrementVersion();
        next.addCustomer(new Customer(3, "Mina", "01012345678"));
        Path blocked = Files.writeString(root.resolve("backups"), "not a directory");
        reject(() -> store.save(next), "Injected failure after staging");
        check(store.load().getVersion() == 0 && store.load().getCustomers().isEmpty(), "Previous state intact");
        Files.delete(blocked);
        store.save(next);
        check(store.load().getCustomers().size() == 1, "Retry succeeds");
        next.incrementVersion();
        next.addCustomer(new Customer(3, "Joe", "01112345678"));
        reject(() -> store.save(next), "Duplicate customer");
        check(store.load().getVersion() == 1, "Rejected save leaves pointer unchanged");
    }

    private static void invalidFiles(Path root) throws IOException {
        FileDataStore store = new FileDataStore(root);
        store.save(fixture());
        Path dir = root.resolve("snapshots/0");
        Path manifest = dir.resolve("manifest.properties");
        var values = BackupManager.readProperties(manifest);
        values.setProperty("rows.products.csv", "999");
        try (var writer = Files.newBufferedWriter(manifest)) { values.store(writer, null); }
        check(!store.validateFiles(dir), "Record counts checked");
        values.setProperty("rows.products.csv", "3");
        Path customers = dir.resolve("customers.csv");
        Files.writeString(customers, Files.readString(customers).replace("301,Andrew", "777,Andrew"));
        values.setProperty("sha256.customers.csv", BackupManager.sha256(customers));
        try (var writer = Files.newBufferedWriter(manifest)) { values.store(writer, null); }
        check(!store.validateFiles(dir), "Broken reference with correct checksum");
        reject(store::load, "Changed manifest");
        Files.delete(root.resolve("current_snapshot.properties"));
        reject(store::load, "Missing pointer with existing snapshots");
    }

    @FunctionalInterface
    private interface Action { void run() throws IOException; }

    private static void reject(Action action, String message) {
        try {
            action.run();
            throw new AssertionError(message);
        } catch (IOException expected) {
            // Expected checked persistence failure.
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
