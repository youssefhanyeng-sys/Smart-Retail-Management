package pos_tests;

import transaction.sale.SaleItem;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;
import util.IdGenerator;
import util.IdGenerator.Category;

import java.math.BigDecimal;
import java.util.List;
import java.util.ArrayList;

public class ReturnServiceTest {

    public static void main(String[] args) {

        IdGenerator idGenerator = new IdGenerator();
        ReturnService service = new ReturnService();

        SaleItem original = new SaleItem(
                idGenerator.nextId(Category.TRANSACTION_LINE),
                idGenerator.nextId(Category.PRODUCT),
                "Coffee",
                "Regular",
                "",
                new BigDecimal("3"),
                new BigDecimal("40"),
                new BigDecimal("20"),
                new BigDecimal("14"),
                new BigDecimal("45")
        );

        List<ReturnItem> history = new ArrayList<>();

        // Test 1: First partial return

        ReturnItem first = service.calculateReturnItem(
                original, history, BigDecimal.ONE, false
        );

        check("First partial refund",
                equal(first.getRefundAmountBeforeTax(), "33.33")
                        && equal(first.getReversedTax(), "4.67")
                        && equal(first.getRefundAmount(), "38.00"));

        history.add(first);

        // Test 2: Second partial return

        ReturnItem second = service.calculateReturnItem(
                original, history, BigDecimal.ONE, false
        );

        check("Second partial refund with rounding correction",
                equal(second.getRefundAmountBeforeTax(), "33.34")
                        && equal(second.getReversedTax(), "4.66")
                        && equal(second.getRefundAmount(), "38.00"));

        history.add(second);

        // Test 3: Final partial return

        ReturnItem third = service.calculateReturnItem(
                original, history, BigDecimal.ONE, false
        );

        check("Final partial refund",
                equal(third.getRefundAmountBeforeTax(), "33.33")
                        && equal(third.getReversedTax(), "4.67")
                        && equal(third.getRefundAmount(), "38.00"));

        history.add(third);

        // Test 4: Net refund and tax reconciliation

        BigDecimal totalNetRefund = BigDecimal.ZERO;
        BigDecimal totalReversedTax = BigDecimal.ZERO;

        for (ReturnItem item : history) {

            totalNetRefund = totalNetRefund.add(
                    item.getRefundAmountBeforeTax());

            totalReversedTax = totalReversedTax.add(
                    item.getReversedTax());
        }

        check("Cumulative net refund and tax",
                equal(totalNetRefund, "100.00")
                        && equal(totalReversedTax, "14.00"));

        // Test 5: Total refund reconciliation

        BigDecimal totalRefund =
                totalNetRefund.add(totalReversedTax);

        check("Total refunds equal original payment",
                totalRefund.compareTo(
                        original.getRefundableAmount()) == 0);

        // Test 6: Full return in one operation

        ReturnItem full = service.calculateReturnItem(
                original,
                List.of(),
                new BigDecimal("3"),
                false
        );

        check("Full return in one operation",
                equal(full.getRefundAmount(), "114.00"));

        // Test 7: Return two units at once

        ReturnItem twoUnits = service.calculateReturnItem(
                original,
                List.of(),
                new BigDecimal("2"),
                false
        );

        check("Return two units at once",
                equal(twoUnits.getRefundAmountBeforeTax(), "66.67")
                        && equal(twoUnits.getReversedTax(), "9.33")
                        && equal(twoUnits.getRefundAmount(), "76.00"));

        // Test 8: Restock flag

        ReturnItem restockItem = service.calculateReturnItem(
                original,
                List.of(),
                BigDecimal.ONE,
                true
        );

        check("Preserve requested restock flag",
                restockItem.isRestock()
                        && !first.isRestock());

        // Test 9: Ignore unrelated sale lines

        ReturnItem unrelated = new ReturnItem(
                idGenerator.nextId(Category.TRANSACTION_LINE),
                new BigDecimal("50"),
                new BigDecimal("1000"),
                BigDecimal.ZERO,
                false
        );

        ReturnItem filtered = service.calculateReturnItem(
                original,
                List.of(unrelated),
                BigDecimal.ONE,
                false
        );

        check("Ignore unrelated previous return lines",
                equal(filtered.getRefundAmount(), "38.00")
                        && filtered.getOriginalSaleLineId()
                        == original.getSaleLineId());

        // Test 10: Excessive return quantity

        expectException(
                "Reject quantity above original quantity",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(),
                        new BigDecimal("4"),
                        false)
        );

        // Test 11: Cumulative quantity limit

        expectException(
                "Reject return after full refund",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        original,
                        history,
                        BigDecimal.ONE,
                        false)
        );

        // Test 12: Zero returned quantity

        expectException(
                "Reject zero returned quantity",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(),
                        BigDecimal.ZERO,
                        false)
        );

        // Test 13: Negative returned quantity

        expectException(
                "Reject negative returned quantity",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(),
                        new BigDecimal("-1"),
                        false)
        );

        // Test 14: Missing original item

        expectException(
                "Reject missing original item",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        null,
                        List.of(),
                        BigDecimal.ONE,
                        false)
        );

        // Test 15: Missing refund history

        expectException(
                "Reject null refund history",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        original,
                        null,
                        BigDecimal.ONE,
                        false)
        );

        // Test 16: Invalid history element

        List<ReturnItem> invalidHistory = new ArrayList<>();

        invalidHistory.add(null);

        expectException(
                "Reject null previous return item",
                IllegalArgumentException.class,
                () -> service.calculateReturnItem(
                        original,
                        invalidHistory,
                        BigDecimal.ONE,
                        false)
        );

        // Test 17: Previous refund exceeds original amount

        ReturnItem excessiveRefund = new ReturnItem(
                original.getSaleLineId(),
                BigDecimal.ONE,
                new BigDecimal("101"),
                BigDecimal.ZERO,
                false
        );

        expectException(
                "Reject excessive historical refund",
                IllegalStateException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(excessiveRefund),
                        BigDecimal.ONE,
                        false)
        );

        // Test 18: Inconsistent refund history

        ReturnItem inconsistent = new ReturnItem(
                original.getSaleLineId(),
                BigDecimal.ONE,
                new BigDecimal("80"),
                BigDecimal.ZERO,
                false
        );

        expectException(
                "Reject inconsistent previous refund amounts",
                IllegalStateException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(inconsistent),
                        BigDecimal.ONE,
                        false)
        );

        // Test 19: Unrounded historical amount

        SaleItem unrounded = new SaleItem(
                idGenerator.nextId(Category.TRANSACTION_LINE),
                idGenerator.nextId(Category.PRODUCT),
                "Test product",
                "",
                "",
                new BigDecimal("3"),
                new BigDecimal("0.335"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                BigDecimal.ZERO
        );

        expectException(
                "Reject unrounded historical monetary amount",
                ArithmeticException.class,
                () -> service.calculateReturnItem(
                        unrounded,
                        List.of(),
                        BigDecimal.ONE,
                        false)
        );

        // Test 20: Fractional quantity

        SaleItem weightedProduct = new SaleItem(
                idGenerator.nextId(Category.TRANSACTION_LINE),
                idGenerator.nextId(Category.PRODUCT),
                "Coffee beans",
                "",
                "",
                new BigDecimal("2.5"),
                new BigDecimal("40"),
                BigDecimal.ZERO,
                new BigDecimal("14"),
                new BigDecimal("60")
        );

        ReturnItem fractionalReturn =
                service.calculateReturnItem(
                        weightedProduct,
                        List.of(),
                        new BigDecimal("0.5"),
                        true
                );

        check("Fractional quantity refund",
                equal(fractionalReturn.getReturnedQuantity(), "0.5")
                        && equal(fractionalReturn.getRefundAmountBeforeTax(), "20")
                        && equal(fractionalReturn.getReversedTax(), "2.80")
                        && equal(fractionalReturn.getRefundAmount(), "22.80"));

        // Test 21: Fully discounted product

        SaleItem freeProduct = new SaleItem(
                idGenerator.nextId(Category.TRANSACTION_LINE),
                idGenerator.nextId(Category.PRODUCT),
                "Complimentary coffee",
                "",
                "",
                BigDecimal.ONE,
                new BigDecimal("40"),
                new BigDecimal("40"),
                BigDecimal.ZERO,
                new BigDecimal("15")
        );

        ReturnItem freeReturn = service.calculateReturnItem(
                freeProduct,
                List.of(),
                BigDecimal.ONE,
                false
        );

        check("Zero-value refund calculation",
                freeReturn.getRefundAmount().signum() == 0);

        // Test 22: Historical sale preservation

        check("Original sale item remains unchanged",
                equal(original.getQuantity(), "3")
                        && equal(original.getNetAmount(), "100")
                        && equal(original.getAllocatedTax(), "14")
                        && equal(original.getRefundableAmount(), "114")
                        && history.size() == 3);

        // Test 23: Incorrect previous net refund

        ReturnItem underRefunded = new ReturnItem(
                original.getSaleLineId(),
                BigDecimal.ONE,
                new BigDecimal("20.00"),
                new BigDecimal("4.67"),
                false
        );

        expectException(
                "Reject incorrect historical net refund",
                IllegalStateException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(underRefunded),
                        BigDecimal.ONE,
                        false)
        );

        // Test 24: Incorrect previous reversed tax

        ReturnItem incorrectTax = new ReturnItem(
                original.getSaleLineId(),
                BigDecimal.ONE,
                new BigDecimal("33.33"),
                new BigDecimal("2.00"),
                false
        );

        expectException(
                "Reject incorrect historical reversed tax",
                IllegalStateException.class,
                () -> service.calculateReturnItem(
                        original,
                        List.of(incorrectTax),
                        BigDecimal.ONE,
                        false)
        );

        System.out.println("------------------------------");
        System.out.println("ALL 24 RETURN SERVICE TESTS PASSED");

        System.out.println();
        System.out.println("REFUND SUMMARY:");

        System.out.println("First refund: "
                + first.getRefundAmount());

        System.out.println("Second refund: "
                + second.getRefundAmount());

        System.out.println("Third refund: "
                + third.getRefundAmount());

        System.out.println("Total net refund: "
                + totalNetRefund);

        System.out.println("Total reversed tax: "
                + totalReversedTax);

        System.out.println("Total refunded: "
                + totalRefund);
    }

    private static boolean equal(BigDecimal actual,
                                 String expected) {

        return actual.compareTo(
                new BigDecimal(expected)) == 0;
    }

    private static void expectException(
            String testName,
            Class<? extends RuntimeException> expected,
            Runnable operation) {

        boolean exceptionCaught = false;

        try {
            operation.run();

        } catch (RuntimeException e) {

            exceptionCaught = expected.isInstance(e);
        }

        check(testName, exceptionCaught);
    }

    private static void check(String testName,
                              boolean condition) {

        if (!condition) {
            throw new AssertionError("FAILED: " + testName);
        }

        System.out.println("PASS: " + testName);
    }
}