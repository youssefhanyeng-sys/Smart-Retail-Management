package ui.console;

import customer_loyalty.CustomerManager;
import customer_loyalty.LoyaltyService;
import order.OrderStatus;
import payment.*;
import util.IdGenerator;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

public class RefundIntegrationTest {
    public static void main(String[] args) {
        for (PaymentMethod method : List.of(new CashPayment(BigDecimal.valueOf(500)),
                new CardPayment("CARD-1", true), new DigitalWalletPayment("Wallet", "W-1", true))) {
            returns(method);
        }
        declined();
        System.out.println("Refund integration passed");
    }

    private static void returns(PaymentMethod method) {
        var ids = new IdGenerator();
        var customers = new CustomerManager(ids);
        var customer = customers.saveProfile(null, "Andrew", "01000000000", "andrew@example.com");
        var loyalty = new LoyaltyService(customers, ids);
        var account = loyalty.enrollCustomer(customer.getCustomerId());
        var shop = new DemoShop(ids, loyalty);
        var order = shop.draft(customer);
        shop.add(order, shop.coffeeId(), 3, true, true, "Hot");
        shop.add(order, "2", 2, false, false, "");
        shop.applyOffer(order);
        var receipt = shop.pay(order, method);
        String original = receipt.formatReceipt();
        var stock = shop.inventory();
        int number = receipt.getReceiptNumber();
        int coffee = receipt.getItems().getFirst().getSaleLineId();
        int cookie = receipt.getItems().getLast().getSaleLineId();
        var quantities = Map.of(coffee, 1, cookie, 1);
        check(account.getPointsBalance() == 24, "Starting points");
        reject(() -> shop.quoteRefund(number, quantities, "Early"));
        int ticket = shop.pending().getFirst().getTicketId();
        for (var state : List.of(OrderStatus.PAID, OrderStatus.PREPARING, OrderStatus.READY))
            shop.advance(ticket, state);
        reject(() -> shop.quoteRefund(999, quantities, "Wrong receipt"));
        reject(() -> shop.quoteRefund(number, Map.of(999, 1), "Wrong line"));
        reject(() -> shop.quoteRefund(number, quantities, "  "));
        reject(() -> shop.quoteRefund(number, Map.of(), "Empty"));
        reject(() -> shop.quoteRefund(number, Map.of(cookie, -1), "Invalid"));
        reject(() -> shop.quoteRefund(number, Map.of(coffee, 1, cookie, 3), "Too many"));
        var quote = shop.quoteRefund(number, quantities, "Mixed return");
        check(quote.amount().compareTo(BigDecimal.valueOf(90)) == 0 && quote.points() == 9, "Incorrect quote");
        reject(() -> shop.postRefund(quote, false));
        var altered = new DemoShop.RefundQuote(number, quote.saleId(), quote.priorLines(), quantities,
                quote.reason(), BigDecimal.ONE, quote.tax(), quote.points());
        reject(() -> shop.postRefund(altered, true));
        check(shop.returnSale(number).history().isEmpty() && account.getPointsBalance() == 24, "Rejected refund posted");
        var result = shop.postRefund(quote, true);
        check(result.getItems().size() == 2 && result.getApproverId() != result.getEmployeeId(), "Approval");
        check(result.getRefundResult().getPaymentMethod().equals(method.getMethodName())
                && result.getRefundResult().getReference().equals(receipt.getPayment().getReference()),
                "Wrong refund tender");
        check(account.getPointsBalance() == 15, "Partial points");
        // Both items still have quantity remaining, so a duplicate must be rejected by the quote guard.
        reject(() -> shop.postRefund(quote, true));
        check(shop.returnSale(number).history().size() == 1, "Duplicate posting");
        var rest = shop.quoteRefund(number, Map.of(coffee, 2, cookie, 1), "Remainder");
        shop.postRefund(rest, true);
        var finalState = shop.returnSale(number);
        check(finalState.refunded().compareTo(receipt.getTotal()) == 0
                && finalState.lines().stream().allMatch(line -> line.remaining() == 0), "Full refund");
        reject(() -> shop.quoteRefund(number, Map.of(cookie, 1), "Excess"));
        check(account.getPointsBalance() == 0 && stock.equals(shop.inventory()), "Points or food restocked");
        check(receipt.formatReceipt().equals(original) && shop.orderHistory(null).getFirst().refunded()
                .compareTo(receipt.getTotal()) == 0, "Order and receipt history");
    }

    private static void declined() {
        var ids = new IdGenerator();
        var customers = new CustomerManager(ids);
        var member = customers.saveProfile(null, "Alex", "01100000000", "alex@example.com");
        var loyalty = new LoyaltyService(customers, ids);
        var account = loyalty.enrollCustomer(member.getCustomerId());
        var shop = new DemoShop(ids, loyalty);
        var order = shop.draft(member);
        shop.add(order, "2", 2, false, false, "");
        var receipt = shop.pay(order, new CardPayment("REF", true) {
            @Override public PaymentResult refund(BigDecimal amount, String reference) {
                return new CardPayment(reference, false).refund(amount, reference);
            }
        });
        var quote = shop.quoteRefund(receipt.getReceiptNumber(),
                Map.of(receipt.getItems().getFirst().getSaleLineId(), 1), "Declined");
        String report = shop.report();
        reject(() -> shop.postRefund(quote, true));
        check(account.getPointsBalance() == 5 && report.equals(shop.report())
                && shop.returnSale(receipt.getReceiptNumber()).history().isEmpty(), "Declined refund posted");
    }

    private static void reject(Runnable work) {
        try { work.run(); }
        catch (IllegalArgumentException | IllegalStateException | SecurityException expected) { return; }
        throw new AssertionError("Expected rejection");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
