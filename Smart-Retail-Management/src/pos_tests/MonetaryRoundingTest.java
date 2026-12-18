package pos_tests;

import payment.CashPayment;
import payment.PaymentResult;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;

public class MonetaryRoundingTest {

    private static int passed = 0;
    private static int failed = 0;

    public static void main(String[] args) {

        SaleItem firstItem = new SaleItem(
                "LINE-001",
                "PRODUCT-001",
                "Coffee Beans",
                "",
                "",
                new BigDecimal("0.333"),
                new BigDecimal("99.99"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("15.00")
        );

        SaleItem secondItem = new SaleItem(
                "LINE-002",
                "PRODUCT-001",
                "Coffee Beans",
                "",
                "",
                new BigDecimal("0.333"),
                new BigDecimal("99.99"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                new BigDecimal("15.00")
        );

        CashPayment cash = new CashPayment(
                new BigDecimal("100.00")
        );

        PaymentResult payment = cash.pay(
                new BigDecimal("66.59")
        );

        Sale sale = new Sale(
                "SALE-001",
                "EMP-001",
                LocalDateTime.now(),
                "",
                "ORDER-001",
                null,
                "SHIFT-001",
                List.of(firstItem, secondItem),
                payment
        );

        SaleItem first = sale.getItems().get(0);
        SaleItem second = sale.getItems().get(1);

        // Test 1: Correct final sale total

        check(
                "Correct sale total",
                sale.getTotal().compareTo(
                        new BigDecimal("66.59")) == 0
        );

        // Test 2: Receipt line reconciliation

        BigDecimal firstLineTotal =
                first.getRefundableAmount()
                        .setScale(2, RoundingMode.HALF_UP);

        BigDecimal secondLineTotal =
                second.getRefundableAmount()
                        .setScale(2, RoundingMode.HALF_UP);

        BigDecimal combinedLineTotal =
                firstLineTotal.add(secondLineTotal);

        check(
                "Line totals equal sale total",
                combinedLineTotal.compareTo(
                        sale.getTotal()) == 0
        );

        ReturnService returnService = new ReturnService();

        // Test 3: Full refund reconciliation

        try {

            ReturnItem firstRefund =
                    returnService.calculateReturnItem(
                            first,
                            List.of(),
                            first.getQuantity(),
                            false
                    );

            ReturnItem secondRefund =
                    returnService.calculateReturnItem(
                            second,
                            List.of(),
                            second.getQuantity(),
                            false
                    );

            BigDecimal totalRefund =
                    firstRefund.getRefundAmount().add(
                            secondRefund.getRefundAmount());

            check(
                    "Full refunds equal original sale total",
                    totalRefund.compareTo(
                            sale.getTotal()) == 0
            );

        } catch (Exception exception) {

            check(
                    "Full refund calculation: " +
                            exception.getMessage(),
                    false
            );
        }

        // Test 4: Partial refund reconciliation

        try {

            ReturnItem firstPartialRefund =
                    returnService.calculateReturnItem(
                            first,
                            List.of(),
                            new BigDecimal("0.100"),
                            false
                    );

            ReturnItem secondPartialRefund =
                    returnService.calculateReturnItem(
                            first,
                            List.of(firstPartialRefund),
                            new BigDecimal("0.233"),
                            false
                    );

            BigDecimal partialRefundTotal =
                    firstPartialRefund.getRefundAmount()
                            .add(secondPartialRefund
                                    .getRefundAmount());

            check(
                    "Partial refunds equal recorded line total",
                    partialRefundTotal.compareTo(
                            firstLineTotal) == 0
            );

        } catch (Exception exception) {

            check(
                    "Partial refund calculation: " +
                            exception.getMessage(),
                    false
            );
        }

        System.out.println("------------------------------");

        System.out.println("ROUNDING SUMMARY:");

        System.out.println("Exact line price: "
                + firstItem.getQuantity().multiply(
                firstItem.getOriginalUnitPrice()));

        System.out.println("First line total: "
                + firstLineTotal);

        System.out.println("Second line total: "
                + secondLineTotal);

        System.out.println("Combined line total: "
                + combinedLineTotal);

        System.out.println("Recorded sale total: "
                + sale.getTotal());

        System.out.println("------------------------------");

        System.out.println("Passed: " + passed);
        System.out.println("Failed: " + failed);

        if (failed > 0) {
            throw new AssertionError(
                    "Monetary rounding tests failed"
            );
        }
    }

    private static void check(
            String testName,
            boolean condition) {

        if (condition) {

            passed++;

            System.out.println("PASS: " + testName);

        } else {

            failed++;

            System.out.println("FAIL: " + testName);
        }
    }
}
