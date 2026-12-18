package pos_tests;

import payment.CashPayment;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;
import receipt.Receipt;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class MonetaryAllocationTest {

    private static int passed = 0;

    public static void main(String[] args) {

        // Two weighted products with fractional discounts and taxes.

        SaleItem first = createItem(
                "LINE-001",
                "0.333",
                "99.99",
                "3.329667",
                "4.19538042"
        );

        SaleItem second = createItem(
                "LINE-002",
                "0.333",
                "99.99",
                "3.329667",
                "4.19538042"
        );

        Sale sale = createSale(
                "SALE-001",
                List.of(first, second),
                "68.32"
        );

        SaleItem postedFirst = sale.getItems().get(0);
        SaleItem postedSecond = sale.getItems().get(1);

        // Test 1: Final payment amount.

        check(
                "Correct final sale total",
                moneyEquals(sale.getTotal(), "68.32")
        );

        // Test 2: Net revenue.

        check(
                "Correct rounded net revenue",
                moneyEquals(sale.getNetRevenue(), "59.93")
        );

        // Test 3: Discount allocation.

        check(
                "Correct total allocated discount",
                moneyEquals(sale.getDiscount(), "6.66")
        );

        // Test 4: Tax allocation.

        check(
                "Correct total allocated tax",
                moneyEquals(sale.getTaxAmount(), "8.39")
        );

        // Test 5: Recorded gross amount.

        check(
                "Correct recorded gross amount",
                moneyEquals(sale.getGrossAmount(), "66.59")
        );

        // Test 6: First line allocation.

        check(
                "Correct first line allocation",
                moneyEquals(postedFirst.getNetAmount(), "29.97")
                        && moneyEquals(
                        postedFirst.getAllocatedDiscount(), "3.33")
                        && moneyEquals(
                        postedFirst.getAllocatedTax(), "4.20")
        );

        // Test 7: Second line rounding correction.

        check(
                "Correct second line allocation",
                moneyEquals(postedSecond.getNetAmount(), "29.96")
                        && moneyEquals(
                        postedSecond.getAllocatedDiscount(), "3.33")
                        && moneyEquals(
                        postedSecond.getAllocatedTax(), "4.19")
        );

        // Test 8: Preserve original exact values.

        check(
                "Original sale items remain unchanged",
                moneyEquals(first.getNetAmount(), "29.967003")
                        && moneyEquals(
                        first.getAllocatedTax(), "4.19538042")
                        && moneyEquals(
                        second.getNetAmount(), "29.967003")
        );

        // Test 9: Posted line totals reconcile.

        BigDecimal combinedTotal =
                postedFirst.getRefundableAmount()
                        .add(postedSecond.getRefundableAmount());

        check(
                "Posted line totals reconcile with payment",
                combinedTotal.compareTo(sale.getTotal()) == 0
        );

        // Test 10: Receipt reconciliation.

        Receipt receipt = new Receipt(
                "REC-001",
                sale,
                "ORDER-001",
                "Guest",
                "Ahmed",
                "Smart Coffee",
                "Cairo, Egypt",
                "EGP",
                LocalDateTime.now()
        );

        String formattedReceipt = receipt.formatReceipt();

        check(
                "Receipt displays reconciled monetary amounts",
                moneyEquals(receipt.getSubtotal(), "66.59")
                        && moneyEquals(
                        receipt.getDiscount(), "6.66")
                        && moneyEquals(receipt.getTax(), "8.39")
                        && moneyEquals(receipt.getTotal(), "68.32")
                        && formattedReceipt.contains(
                        "Line total: 34.17 EGP")
                        && formattedReceipt.contains(
                        "Line total: 34.15 EGP")
        );

        ReturnService returnService = new ReturnService();

        ReturnItem firstRefund =
                returnService.calculateReturnItem(
                        postedFirst,
                        List.of(),
                        postedFirst.getQuantity(),
                        false
                );

        ReturnItem secondRefund =
                returnService.calculateReturnItem(
                        postedSecond,
                        List.of(),
                        postedSecond.getQuantity(),
                        false
                );

        // Test 11: Full refund reconciliation.

        check(
                "Full refunds equal original payment",
                firstRefund.getRefundAmount()
                        .add(secondRefund.getRefundAmount())
                        .compareTo(sale.getTotal()) == 0
        );

        // Test 12: Reversed tax reconciliation.

        check(
                "Total reversed tax equals recorded tax",
                firstRefund.getReversedTax()
                        .add(secondRefund.getReversedTax())
                        .compareTo(sale.getTaxAmount()) == 0
        );

        // Test 13: Partial refund reconciliation.

        ReturnItem partialOne =
                returnService.calculateReturnItem(
                        postedFirst,
                        List.of(),
                        decimal("0.100"),
                        false
                );

        ReturnItem partialTwo =
                returnService.calculateReturnItem(
                        postedFirst,
                        List.of(partialOne),
                        decimal("0.233"),
                        false
                );

        check(
                "Partial refunds reconcile with posted line",
                partialOne.getRefundAmount()
                        .add(partialTwo.getRefundAmount())
                        .compareTo(
                                postedFirst.getRefundableAmount()) == 0
        );

        // Test 14: Sub-piaster rounding boundary.
        // This directly tests Sale using an unrounded tax input.

        SaleItem tinyItem = createItem(
                "LINE-003",
                "0.001",
                "4.90",
                "0",
                "0.000686"
        );

        Sale tinySale = createSale(
                "SALE-002",
                List.of(tinyItem),
                "0.01"
        );

        check(
                "Preserve combined total at rounding boundary",
                moneyEquals(tinySale.getTotal(), "0.01")
                        && moneyEquals(
                        tinySale.getTaxAmount(), "0.00")
                        && moneyEquals(
                        tinySale.getNetRevenue(), "0.01")
        );

        // Test 15: Completely discounted weighted product.

        SaleItem freeItem = createItem(
                "LINE-004",
                "0.333",
                "99.99",
                "33.29667",
                "0"
        );

        Sale freeSale = createSale(
                "SALE-003",
                List.of(freeItem),
                "0.00"
        );

        ReturnItem freeReturn =
                returnService.calculateReturnItem(
                        freeSale.getItems().get(0),
                        List.of(),
                        decimal("0.333"),
                        false
                );

        check(
                "Completely discounted product remains refundable at zero",
                moneyEquals(freeSale.getTotal(), "0.00")
                        && moneyEquals(
                        freeSale.getNetRevenue(), "0.00")
                        && moneyEquals(
                        freeReturn.getRefundAmount(), "0.00")
        );

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed +
                        " MONETARY ALLOCATION TESTS PASSED"
        );

        System.out.println("\nFINANCIAL SUMMARY:");

        System.out.println("Subtotal: "
                + sale.getGrossAmount());

        System.out.println("Discount: "
                + sale.getDiscount());

        System.out.println("Net revenue: "
                + sale.getNetRevenue());

        System.out.println("Tax: "
                + sale.getTaxAmount());

        System.out.println("Total: "
                + sale.getTotal());

        System.out.println("Full refunded amount: "
                + firstRefund.getRefundAmount()
                .add(secondRefund.getRefundAmount()));
    }

    private static SaleItem createItem(
            String lineId,
            String quantity,
            String unitPrice,
            String discount,
            String tax) {

        return new SaleItem(
                lineId,
                "PRODUCT-001",
                "Coffee Beans",
                "",
                "",
                decimal(quantity),
                decimal(unitPrice),
                decimal(discount),
                decimal(tax),
                BigDecimal.ZERO
        );
    }

    private static Sale createSale(
            String saleId,
            List<SaleItem> items,
            String paymentAmount) {

        CashPayment cash = new CashPayment(
                decimal(paymentAmount)
        );

        return new Sale(
                saleId,
                "EMP-001",
                LocalDateTime.now(),
                "",
                "ORDER-" + saleId,
                null,
                "SHIFT-001",
                items,
                cash.pay(decimal(paymentAmount))
        );
    }

    private static BigDecimal decimal(String value) {

        return new BigDecimal(value);
    }

    private static boolean moneyEquals(
            BigDecimal actual,
            String expected) {

        return actual.compareTo(decimal(expected)) == 0;
    }

    private static void check(
            String testName,
            boolean condition) {

        if (!condition) {
            throw new AssertionError("FAIL: " + testName);
        }

        passed++;

        System.out.println("PASS: " + testName);
    }
}
