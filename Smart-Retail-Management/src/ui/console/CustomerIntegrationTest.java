package ui.console;

import customer_loyalty.*;
import order.OrderStatus;
import payment.CashPayment;
import util.IdGenerator;

import java.math.BigDecimal;
import java.util.List;

public final class CustomerIntegrationTest {
    private final IdGenerator ids = new IdGenerator();
    private final CustomerManager customers = new CustomerManager(ids);
    private final LoyaltyService loyalty = new LoyaltyService(customers, ids);
    private final DemoShop shop = new DemoShop(ids, loyalty);

    public static void main(String[] args) {
        new CustomerIntegrationTest().run();
        System.out.println("Customer and loyalty integration passed");
    }

    private void run() {
        reject(() -> customers.saveProfile(null, "123", "01123456789", "test@example.com"));
        reject(() -> customers.saveProfile(null, "Alex", null, "test@example.com"));
        Customer first = customers.saveProfile(null, " Alex ", "01123456789", "one@example.com");
        Customer second = customers.saveProfile(null, "Alex", "01234567890", "two@example.com");
        check(first.getCustomerId() == 1 && customers.searchActive("aLeX").size() == 2, "Name lookup");
        check(customers.searchActive("1234567890").equals(List.of(second)), "Phone lookup");
        reject(() -> customers.saveProfile(2, "Changed", first.getPhone(), "new@example.com"));
        reject(() -> customers.saveProfile(2, "Changed", second.getPhone(), "ONE@example.com"));
        check(second.getFullName().equals("Alex") && second.getEmail().equals("two@example.com"), "Partial edit");

        var beforeEnrollment = purchase(first, 1);
        var account = loyalty.enrollCustomer(first.getCustomerId());
        var silver = purchase(first, 10);
        check(account.getPointsBalance() == 50 && account.getTier() == MembershipTier.SILVER, "Silver");
        check(loyalty.enrollCustomer(1) == account, "Enrollment reset");
        loyalty.awardPoints(silver.sale());
        check(account.getPointsBalance() == 50, "Duplicate award");
        refund(beforeEnrollment, 1);
        check(account.getPointsBalance() == 50, "Reversed points never awarded");
        var gold = purchase(first, 20);
        check(account.getTier() == MembershipTier.GOLD && account.getPointsBalance() == 150, "Gold");
        refund(gold, 1);
        check(account.getTier() == MembershipTier.SILVER && account.getPointsBalance() == 145, "Partial refund");
        refund(gold, 19);
        refund(silver, 1);
        check(account.getPointsBalance() == 45 && account.getTier() == MembershipTier.REGULAR, "Tier downgrade");
        var history = shop.customerHistory(1);
        var latestOrder = shop.orderHistory(null).getFirst();
        check(latestOrder.refunded().compareTo(BigDecimal.valueOf(1000)) == 0
                && latestOrder.total().equals(gold.receipt().getTotal())
                && latestOrder.status() == OrderStatus.COMPLETED, "Refund overwrote original order");
        check(history.size() == 3 && history.getFirst().refunded().compareTo(BigDecimal.valueOf(1000)) == 0,
                "History refund total");
        check(shop.customerHistory(2).isEmpty(), "Same-name customer history leaked");
        reject(() -> shop.customerHistory(0));
        customers.saveProfile(1, "Alex Green", first.getPhone(), first.getEmail());
        check(silver.receipt().getCustomerName().equals("Alex") && shop.customerHistory(1).size() == 3,
                "Edit changed purchase snapshot");
        var draft = shop.draft(first);
        shop.add(draft, shop.coffeeId(), 1, false, false, "");
        first.deactivate();
        reject(() -> shop.pay(draft, new CashPayment(BigDecimal.valueOf(50))));
        check(draft.getStatus() == OrderStatus.DRAFT && shop.history().size() == 3, "Inactive checkout");
        reject(() -> customers.saveProfile(1, "Alex", first.getPhone(), first.getEmail()));
        reject(() -> shop.customerHistory(1));
        check(customers.searchActive("").equals(List.of(second)), "Inactive search");
    }

    private DemoShop.Purchase purchase(Customer customer, int count) {
        var draft = shop.draft(customer);
        shop.add(draft, shop.coffeeId(), count, false, false, "");
        var receipt = shop.pay(draft, new CashPayment(draft.calculateTotal()));
        int ticket = shop.pending().getFirst().getTicketId();
        shop.advance(ticket);
        shop.advance(ticket);
        shop.advance(ticket);
        return shop.purchase(receipt.getReceiptNumber());
    }

    private void refund(DemoShop.Purchase purchase, int quantity) {
        var quote = shop.quoteRefund(purchase.receipt().getReceiptNumber(),
                java.util.Map.of(purchase.sale().getItems().getFirst().getSaleLineId(), quantity), "Training refund");
        shop.postRefund(quote, true);
    }

    private static void reject(Runnable action) {
        try { action.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid operation accepted");
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
