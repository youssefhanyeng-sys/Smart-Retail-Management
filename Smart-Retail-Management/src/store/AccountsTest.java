package store;

import business_errors.BusinessException;
import expense_transaction_queries.Expense;
import expense_transaction_queries.FinancialReport;
import inventory.MovementType;
import order.OrderType;
import payment.CashPayment;
import persistence.AppState;
import persistence.FileDataStore;
import persistence.StateCoordinator;
import product.Product;
import receipt.Receipt;
import transaction.returns.Return;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.Map;

/**
 * The money side on the sample shop: a discounted dine-in sale for a loyalty customer,
 * a refund that restocks, waste, an expense and a cash shift, then the profit and loss.
 */
public final class AccountsTest {
    private static int passed;

    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("coffee-accounts-");
        try {
            run(folder);
            System.out.println("Accounts checks passed (" + passed + ")");
        } finally {
            try (var files = Files.walk(folder)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void run(Path folder) throws Exception {
        StateCoordinator state = new StateCoordinator(new FileDataStore(folder));
        Clock clock = Clock.systemDefaultZone();
        SampleData.seed(state, clock);
        check(state.getCurrentState().validateReferences(), "Sample data is consistent");
        LiveStore store = new LiveStore(state, clock);
        Accounts accounts = store.accounts();
        char[] pw = SampleData.PASSWORD.toCharArray();
        StaffSession cashier = store.login("cashier", pw.clone());
        StaffSession manager = store.login("manager", pw.clone());
        StaffSession owner = store.login("owner", pw.clone());
        LocalDate today = LocalDate.now(clock);

        // Shift: opened with a float, after the cashier confirms their password.
        rejects(() -> accounts.openShift(cashier, "wrong".toCharArray(), new BigDecimal("500")), "Wrong password");
        var shift = accounts.openShift(cashier, pw.clone(), new BigDecimal("500"));
        check(shift.open() && accounts.currentShift(cashier) != null, "Shift opened");
        rejects(() -> accounts.openShift(cashier, pw.clone(), BigDecimal.ONE), "Second open shift");

        // Sale: latte + croissant, dine-in table 4, Laila, manager-approved 20 off.
        Cart cart = new Cart();
        cart.add(new Cart.Line(productId(state, "Latte"), "V1", Map.of(), 1, ""));
        cart.add(new Cart.Line(productId(state, "Butter croissant"), null, Map.of(), 1, ""));
        cart.setOrderType(OrderType.DINE_IN);
        rejects(() -> store.preview(cashier, cart), "Dine-in without a table");
        cart.setTableNumber(4);
        int laila = store.findCustomers(cashier, "0101111").getFirst().getId();
        cart.setCustomerId(laila);
        int managerOff = store.catalog(cashier).getDiscounts().stream().filter(LiveStore.DiscountView::needsApproval)
                .findFirst().orElseThrow().getPolicyId();
        cart.setDiscountPolicyId(managerOff);
        check(store.discountNeedsApproval(cashier, cart), "Discount needs approval");
        rejects(() -> store.checkout(cashier, cart, new CashPayment(new BigDecimal("200"))),
                "Unapproved discount");
        rejects(() -> store.checkout(cashier, cart, new CashPayment(new BigDecimal("200")), "cashier", pw.clone()),
                "Cashier approves own discount");
        Receipt receipt = store.checkout(cashier, cart, new CashPayment(new BigDecimal("200")), "manager", pw.clone());
        check(receipt.getTotal().compareTo(new BigDecimal("96.90")) == 0, "Discounted total " + receipt.getTotal());
        AppState saved = state.getCurrentState();
        check(saved.getOrders().getFirst().getTableSessionId() == 4
                && saved.getKitchenTickets().getFirst().getTableNumber() == 4, "Table saved on order and ticket");
        check(saved.getLoyaltyAccounts().getFirst().getPointsBalance() > 0, "Points earned");
        int earned = saved.getLoyaltyAccounts().getFirst().getPointsBalance();

        // Hand over, then refund the croissant: restocked, points reversed.
        int ticket = saved.getKitchenTickets().getFirst().getTicketId();
        StaffSession barista = store.login("barista", pw.clone());
        store.advanceTicket(barista, ticket, null);
        store.advanceTicket(barista, ticket, null);
        check(store.alerts(cashier).stream().anyMatch(a -> a.getType() == notification.NotificationType.ORDER_READY
                && a.getMessage().contains("Laila")), "Ready order alert");
        check(store.alerts(manager).stream().anyMatch(a -> a.getType() == notification.NotificationType.EXPIRING_SOON
                && a.getMessage().startsWith("Croissants")), "Expiry alert names the item");
        check(store.alerts(barista).stream().noneMatch(a -> a.getType() == notification.NotificationType.EXPIRING_SOON),
                "Baristas do not get stock alerts");
        store.advanceTicket(cashier, ticket, null);
        check(store.alerts(cashier).stream().noneMatch(a -> a.getType() == notification.NotificationType.ORDER_READY),
                "Alert gone after hand-over");
        var sale = store.findSale(cashier, receipt.getReceiptNumber());
        int croissantLine = sale.getLines().stream().filter(l -> l.getDescription().startsWith("Butter croissant"))
                .findFirst().orElseThrow().getSaleLineId();
        var quote = store.quoteRefund(cashier, receipt.getReceiptNumber(),
                Map.of(croissantLine, BigDecimal.ONE), "Stale");
        Return refund = store.refund(cashier, quote, "manager", pw.clone(), true);
        check(refund.getTotal().compareTo(new BigDecimal("41.53")) == 0, "Refund amount " + refund.getTotal());
        check(refund.getItems().getFirst().isRestock(), "Sealed item restocked");
        check(refund.getShiftId() == Integer.parseInt(shift.getId()), "Refund on the cashier's shift");
        saved = state.getCurrentState();
        check(saved.getStockMovements().stream().anyMatch(m -> m.getType() == MovementType.RETURN),
                "Restock movement saved");
        check(saved.getLoyaltyAccounts().getFirst().getPointsBalance() < earned, "Points reversed");
        rejects(() -> store.refund(cashier, quote, "manager", pw.clone(), true), "Same refund twice");

        // Waste and an expense.
        String milk = saved.getStockItems().stream().filter(s -> s.getName().equals("Milk")).findFirst()
                .orElseThrow().getStockId();
        store.backOffice().recordWaste(manager, milk, new BigDecimal("100"), "Spilled");
        rejects(() -> accounts.recordExpense(cashier, Expense.Category.RENT, "Rent", new BigDecimal("1000"),
                today, ""), "Cashier records expenses");
        rejects(() -> accounts.recordExpense(manager, Expense.Category.RENT, "Rent", new BigDecimal("1000"),
                today.plusDays(1), ""), "Future expense");
        accounts.recordExpense(manager, Expense.Category.RENT, "December rent", new BigDecimal("1000"), today,
                "Transfer 55");
        check(accounts.expenses(owner, today, today).size() == 1, "Expense listed");

        // Close the shift 5.37 short: 500 + 96.90 cash sale - 41.53 cash refund = 555.37 expected.
        var closed = accounts.closeShift(cashier, pw.clone(), new BigDecimal("550"));
        check(closed.getExpectedCash().compareTo(new BigDecimal("555.37")) == 0, "Expected cash " + closed.getExpectedCash());
        check(closed.getDifference().compareTo(new BigDecimal("-5.37")) == 0, "Cash difference");
        check(state.getCurrentState().getTransactions().stream()
                .filter(t -> t instanceof transaction.sale.Sale).allMatch(t -> ((transaction.sale.Sale) t)
                        .getShiftId() == Integer.parseInt(shift.getId())), "Sale stamped with the shift");

        // Profit and loss.
        rejects(() -> accounts.report(cashier, today, today), "Cashier sees reports");
        FinancialReport report = accounts.report(owner, today, today);
        check(eq(report.getGrossSales(), "105.00") && eq(report.getDiscounts(), "20.00") && report.getSalesCount() == 1,
                "Gross sales and discounts");
        check(eq(report.getRefunds(), "36.43") && report.getRefundCount() == 1, "Refunds before tax");
        check(eq(report.netSales(), "48.57"), "Net sales " + report.netSales());
        // Latte: 18 g beans x 0.60 + 200 ml milk x 0.04 = 18.80. The croissant (12.00) came back.
        check(eq(report.getCostOfGoodsSold(), "18.80"), "Cost of goods sold " + report.getCostOfGoodsSold());
        check(eq(report.grossProfit(), "29.77"), "Gross profit");
        check(eq(report.getWasteAndCorrections(), "4.00"), "Waste at cost");
        check(eq(report.getExpenseTotal(), "1000.00"), "Expenses");
        check(eq(report.operatingProfit(), "-974.23"), "Operating profit " + report.operatingProfit());
        check(eq(report.getTaxCollected(), "6.80"), "Tax collected after refund");
        check(eq(report.getPurchases(), "3002.00") && eq(report.getPurchasesPaid(), "3002.00"), "Deliveries");
        check(eq(report.getTakingsByMethod().get("CASH"), "55.37"), "Cash takings");
        check(report.format("EGP").contains("Operating profit"), "Printable statement");
        check(accounts.report(owner, today.minusDays(9), today.minusDays(1)).getSalesCount() == 0, "Other dates empty");

        // Loyalty points spent as money off: 0.50 each in a new store, one discount per order.
        check(store.catalog(cashier).getPointValue().compareTo(new BigDecimal("0.50")) == 0, "Point value");
        int balance = state.getCurrentState().getLoyaltyAccounts().getFirst().getPointsBalance();
        Cart pay = new Cart();
        pay.add(new Cart.Line(productId(state, "Water"), null, Map.of(), 1, ""));
        pay.setPointsToRedeem(2);
        rejects(() -> store.preview(cashier, pay), "Points without a customer");
        pay.setCustomerId(laila);
        pay.setPointsToRedeem(balance + 1);
        rejects(() -> store.preview(cashier, pay), "More points than the balance");
        pay.setPointsToRedeem(2);
        pay.setDiscountPolicyId(managerOff);
        rejects(() -> store.preview(cashier, pay), "Points and a discount together");
        pay.setDiscountPolicyId(0);
        check(eq(store.preview(cashier, pay).calculateDiscount(), "1.00"), "Two points take 1.00 off");
        store.checkout(cashier, pay, new CashPayment(new BigDecimal("20")));
        var movements = state.getCurrentState().getLoyaltyMovements();
        check(movements.stream().anyMatch(m -> m.getPointsChange() == -2 && m.getReason().contains("spent")),
                "Points spent are recorded");
        check(state.getCurrentState().getLoyaltyAccounts().getFirst().getPointsBalance() == balance - 2 + 1,
                "Balance: minus 2 spent, plus 1 earned on 14.00");
        rejects(() -> store.backOffice().setPointValue(manager, BigDecimal.ONE), "Manager changes point value");
        store.backOffice().setPointValue(owner, BigDecimal.ONE);
        check(store.catalog(cashier).getPointValue().compareTo(BigDecimal.ONE) == 0, "New point value");
        store.backOffice().setPointValue(owner, BigDecimal.ZERO);
        check(store.catalog(cashier).getPointValue() == null, "Points spending turned off");
        check(new FileDataStore(folder).load().validateReferences(), "Saved data is consistent");
    }

    private static String productId(StateCoordinator state, String name) {
        return state.getCurrentState().getProducts().stream().filter(p -> p.getName().equals(name))
                .map(Product::getProductId).findFirst().orElseThrow();
    }

    private static boolean eq(BigDecimal actual, String expected) {
        return actual != null && actual.compareTo(new BigDecimal(expected)) == 0;
    }

    private interface Action { void run() throws Exception; }

    private static void rejects(Action action, String name) {
        try {
            action.run();
        } catch (BusinessException | IllegalArgumentException | IllegalStateException | SecurityException expected) {
            passed++;
            return;
        } catch (Exception unexpected) {
            throw new AssertionError("FAIL: " + name + " threw " + unexpected, unexpected);
        }
        throw new AssertionError("FAIL: " + name + " was accepted");
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError("FAIL: " + name);
        passed++;
    }
}
