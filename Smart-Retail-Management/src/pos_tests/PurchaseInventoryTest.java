package pos_tests;

import authentication_and_security.Barista;
import authentication_and_security.Employee;
import authentication_and_security.Manager;
import inventory.*;
import supplier.Supplier;
import supplier.SupplierManager;
import transaction.purchase.Purchase;
import transaction.purchase.PurchaseItem;
import transaction.purchase.PurchaseService;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

public class PurchaseInventoryTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    private static final Clock CLOCK = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
    // Test identities only. Production must resolve permissions from the current state.
    private static final Employee manager = new Manager("1", "manager", "010", "manager@example.test", "manager",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee guest = new Barista("5", "guest", "010", "guest@example.test", "guest",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static int passed;

    private static BigDecimal n(String value) {
        return new BigDecimal(value);
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        passed++;
        System.out.println("PASS: " + label);
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable action, String label) {
        try {
            action.run();
        } catch (RuntimeException error) {
            if (!type.isInstance(error)) throw error;
            check(true, label);
            return;
        }
        throw new AssertionError(label);
    }

    public static void main(String[] args) {
        IdGenerator ids = new IdGenerator();
        InventoryManager stock = new InventoryManager(CLOCK, ids, (a, p) -> a == manager);
        persistence.AppState shop = new persistence.AppState();
        SupplierManager suppliers = new SupplierManager(shop, (a, p) -> a == manager);
        PurchaseService purchasing = new PurchaseService(shop, CLOCK, ids, (a, p) -> a == manager, stock, suppliers);

        stock.addStockItem(manager, new StockItem("BEANS", "Beans", MeasurementUnit.GRAM, n("100"), n("1000"), true));
        stock.addStockItem(manager, new StockItem("CUP", "Cup", MeasurementUnit.PIECE, n("10"), n("200"), false));

        // ----- suppliers
        Supplier roaster = new Supplier("1", "Cairo Roasters", "Sara", "010", "a@example.test", "Cairo", "");
        reject(SecurityException.class, () -> suppliers.addSupplier(guest, roaster), "Deny supplier edit");
        suppliers.addSupplier(manager, roaster);
        reject(IllegalArgumentException.class, () -> suppliers.addSupplier(manager, roaster), "Duplicate supplier ID rejected");
        reject(IllegalArgumentException.class, () -> suppliers.addSupplier(manager,
                new Supplier("2", "cairo roasters", "", "", "", "", "")), "Duplicate supplier name rejected");

        // ----- purchase creates lots and one positive movement per line, once
        List<PurchaseItem> lines = List.of(
                new PurchaseItem("BEANS", n("1000"), n("0.8"), TODAY.plusDays(60)),
                new PurchaseItem("CUP", n("100"), n("2"), null));
        reject(SecurityException.class, () -> purchasing.receivePurchase(guest, "1", "INV-1", TODAY, lines,
                n("0"), "", null), "Deny purchase without RECORD_PURCHASE");
        Purchase purchase = purchasing.receivePurchase(manager, "1", "INV-1", TODAY, lines, n("500"), "CASH-1", null);
        check(purchase.getTotal().compareTo(n("1000")) == 0, "Purchase total = 800 + 200");
        check(stock.getAvailableQuantity("BEANS").compareTo(n("1000")) == 0, "Beans lot received");
        check(stock.getAvailableQuantity("CUP").compareTo(n("100")) == 0, "Cups lot received");
        List<StockMovement> moved = purchasing.getMovementsFor(purchase.getTransactionId());
        check(moved.size() == 2 && moved.stream().allMatch(m -> m.getType() == MovementType.PURCHASE
                && m.getQuantityChange().signum() > 0), "One positive PURCHASE movement per line");
        check(moved.get(0).getTotalCost().compareTo(n("800")) == 0, "Movement keeps historical cost");

        // ----- failures change nothing
        reject(IllegalArgumentException.class, () -> purchasing.receivePurchase(manager, "1", "inv-1", TODAY, lines,
                n("0"), "", null), "Duplicate invoice rejected (case-insensitive)");
        reject(IllegalArgumentException.class, () -> purchasing.receivePurchase(manager, "1", "INV-2", TODAY,
                List.of(new PurchaseItem("CUP", n("10"), n("2"), null),
                        new PurchaseItem("BEANS", n("500"), n("1"), null)),
                n("0"), "", null), "Perishable line without expiry rejects whole purchase");
        check(stock.getAvailableQuantity("CUP").compareTo(n("100")) == 0, "Rejected purchase left stock unchanged");
        reject(IllegalArgumentException.class, () -> purchasing.receivePurchase(manager, "1", "INV-3", TODAY.plusDays(1),
                lines, n("0"), "", null), "Future received date rejected");
        reject(IllegalArgumentException.class, () -> purchasing.receivePurchase(manager, "1", "INV-4", TODAY, lines,
                n("5000"), "", null), "Overpayment rejected");
        reject(IllegalArgumentException.class, () -> purchasing.receivePurchase(manager, "1", "INV-5", TODAY,
                List.of(new PurchaseItem("NOPE", n("1"), n("1"), null)), n("0"), "", null), "Unknown stock rejected");
        suppliers.removeSupplier(manager, "1");
        reject(IllegalStateException.class, () -> purchasing.receivePurchase(manager, "1", "INV-6", TODAY, lines,
                n("0"), "", null), "Inactive supplier rejected");
        check(purchasing.findPurchase(purchase.getTransactionId()) == purchase, "History survives supplier deactivation");
        check(purchasing.getPurchaseHistory(manager).size() == 1, "Only the successful purchase is in history");

        // ----- waste and corrections
        String beanLot = moved.get(0).getBatchId();
        reject(SecurityException.class, () -> stock.recordAdjustment(guest, "BEANS", beanLot, n("-10"), "spill",
                MovementType.WASTE), "Deny adjustment without MANAGE_INVENTORY");
        reject(IllegalArgumentException.class, () -> stock.recordAdjustment(manager, "BEANS", beanLot, n("-10"), " ",
                MovementType.WASTE), "Adjustment needs a reason");
        reject(IllegalArgumentException.class, () -> stock.recordAdjustment(manager, "BEANS", beanLot, n("-1001"),
                "too much", MovementType.WASTE), "Waste cannot make stock negative");
        reject(IllegalArgumentException.class, () -> stock.recordAdjustment(manager, "CUP", beanLot, n("-1"),
                "wrong lot", MovementType.WASTE), "Lot must belong to the stock item");
        StockAdjustment waste = stock.recordAdjustment(manager, "BEANS", beanLot, n("-50"), "Dropped bag", MovementType.WASTE);
        check(stock.getAvailableQuantity("BEANS").compareTo(n("950")) == 0, "Waste reduced stock");
        check(waste.getTotal().compareTo(n("40")) == 0 && "STOCK_ADJUSTMENT".equals(waste.getTransactionType()),
                "Waste cost = 50 g x 0.8");
        StockAdjustment fix = stock.recordAdjustment(manager, "BEANS", beanLot, n("20"), "Recount", MovementType.ADJUSTMENT);
        check(stock.getAvailableQuantity("BEANS").compareTo(n("970")) == 0 && fix.getQuantityChange().signum() > 0,
                "Correction restored stock");
        reject(IllegalArgumentException.class, () -> stock.recordAdjustment(manager, "BEANS", beanLot, n("100"),
                "above initial", MovementType.ADJUSTMENT), "Correction cannot exceed lot's initial quantity");
        check(stock.getLedger().size() == 4, "Ledger holds 2 purchase + 2 adjustment movements");

        System.out.println("All " + passed + " checks passed");
    }
}
