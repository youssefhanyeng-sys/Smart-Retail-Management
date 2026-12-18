package pos_tests;

import discount.DiscountPolicy;
import discount.DiscountType;

import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;

import product.UnitProduct;

import java.math.BigDecimal;
import java.time.LocalDate;

public class DiscountOrderIntegrationTest {

    private static int passed = 0;

    public static void main(String[] args) {

        LocalDate today = LocalDate.of(2026, 12, 18);

        Order order = createOrder("001");

        DiscountPolicy percentage = createPolicy(
                "POL-001",
                DiscountType.PERCENTAGE,
                "10",
                "200",
                true
        );

        DiscountPolicy fixed = createPolicy(
                "POL-002",
                DiscountType.FIXED_AMOUNT,
                "30",
                "0",
                false
        );

        DiscountPolicy excessive = createPolicy(
                "POL-003",
                DiscountType.FIXED_AMOUNT,
                "250",
                "0",
                false
        );

        // Calculate discounts using an actual order

        check(
                percentage.isApplicable(order, today),
                "Percentage policy applicable to draft order"
        );

        check(
                equal(
                        percentage.calculateDiscount(order),
                        "20"
                ),
                "Calculate percentage discount from order"
        );

        check(
                equal(fixed.calculateDiscount(order), "30"),
                "Calculate fixed discount from order"
        );

        check(
                equal(
                        excessive.calculateDiscount(order),
                        "200"
                ),
                "Cap discount at order subtotal"
        );

        order.updateQuantity("LINE-001", bd("1"));

        check(
                !percentage.isApplicable(order, today),
                "Reject order below minimum subtotal"
        );

        order.updateQuantity("LINE-001", bd("2"));

        // Validity dates

        check(
                percentage.isApplicable(
                        order, LocalDate.of(2026, 12, 1)),
                "Accept first validity date"
        );

        check(
                percentage.isApplicable(
                        order, LocalDate.of(2026, 12, 31)),
                "Accept last validity date"
        );

        check(
                !percentage.isApplicable(
                        order, LocalDate.of(2026, 11, 30)),
                "Reject policy before validity period"
        );

        check(
                !percentage.isApplicable(
                        order, LocalDate.of(2027, 1, 1)),
                "Reject expired policy"
        );

        // Discount approval information

        check(
                percentage.isRequiresApproval(),
                "Preserve manager approval requirement"
        );

        BigDecimal discount =
                percentage.calculateDiscount(order);

        check(
                equal(order.calculateDiscount(), "0")
                        && order.getDiscountApproverId() == null,
                "Policy calculation does not modify order"
        );

        // Simulate a discount validated by future service

        order.recordValidatedDiscount(
                percentage.getPolicyId(),
                "EMP-MANAGER",
                discount,
                0
        );

        check(
                equal(order.calculateDiscount(), "20")
                        && equal(
                        order.calculateTotal(), "205.20"),
                "Integrate discount with order total"
        );

        check(
                equal(
                        percentage.calculateDiscount(order),
                        "20"
                ),
                "Calculate from original subtotal"
        );

        order.updateQuantity("LINE-001", bd("3"));

        check(
                equal(order.calculateDiscount(), "0")
                        && equal(
                        percentage.calculateDiscount(order),
                        "30"
                ),
                "Recalculate discount after quantity change"
        );

        // Loyalty eligibility

        DiscountPolicy loyalty = createPolicy(
                "POL-004",
                DiscountType.LOYALTY_REWARD,
                "50",
                "0",
                false
        );

        check(
                !loyalty.isApplicable(order, today, true),
                "Reject loyalty reward without customer ID"
        );

        order.setCustomerId("CUS-001");

        check(
                !loyalty.isApplicable(order, today)
                        && !loyalty.isApplicable(
                        order, today, false),
                "Customer ID alone does not verify eligibility"
        );

        check(
                loyalty.isApplicable(order, today, true),
                "Accept externally validated customer eligibility"
        );

        expectException(
                IllegalStateException.class,
                () -> loyalty.calculateDiscount(order),
                "Block unfinished loyalty reward calculation"
        );

        // Deactivated policy

        fixed.deactivate();

        check(
                !fixed.isApplicable(order, today),
                "Reject deactivated policy"
        );

        // Invalid arguments

        expectException(
                IllegalArgumentException.class,
                () -> percentage.isApplicable(null, today),
                "Reject missing order during eligibility check"
        );

        expectException(
                IllegalArgumentException.class,
                () -> percentage.isApplicable(order, null),
                "Reject missing eligibility date"
        );

        expectException(
                IllegalArgumentException.class,
                () -> percentage.calculateDiscount(null),
                "Reject missing order during calculation"
        );

        // Order lifecycle validation

        order.changeStatus(OrderStatus.PAID);

        check(
                !percentage.isApplicable(order, today),
                "Reject applying promotion to paid order"
        );

        Order cancelled = createOrder("002");

        cancelled.cancel();

        check(
                !percentage.isApplicable(cancelled, today),
                "Reject applying promotion to cancelled order"
        );

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed +
                        " DISCOUNT ORDER INTEGRATION TESTS PASSED"
        );
    }

    private static Order createOrder(String id) {

        UnitProduct product = new UnitProduct(
                "PROD-001",
                "MUG-001",
                "Coffee Mug",
                "",
                "CAT-001",
                bd("100"),
                null,
                "STOCK-MUG"
        );

        Order order = new Order(
                "ORDER-" + id,
                "ORD-" + id,
                "Guest",
                "EMP-001",
                OrderType.TAKEAWAY,
                bd("14")
        );

        order.addItem(new OrderItem(
                "LINE-001",
                product,
                bd("2"),
                ""
        ));

        return order;
    }

    private static DiscountPolicy createPolicy(
            String id,
            DiscountType type,
            String value,
            String minimum,
            boolean requiresApproval) {

        return new DiscountPolicy(
                id,
                type.name(),
                type,
                bd(value),
                bd(minimum),
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 31),
                requiresApproval,
                true
        );
    }

    private static BigDecimal bd(String value) {

        return new BigDecimal(value);
    }

    private static boolean equal(
            BigDecimal actual,
            String expected) {

        return actual.compareTo(bd(expected)) == 0;
    }

    private static void check(
            boolean condition,
            String testName) {

        if (!condition) {

            throw new AssertionError(
                    "FAIL: " + testName);
        }

        passed++;

        System.out.println("PASS: " + testName);
    }

    private static void expectException(
            Class<? extends Exception> expectedType,
            Runnable action,
            String testName) {

        try {

            action.run();

        } catch (Exception exception) {

            check(
                    expectedType.isInstance(exception),
                    testName
            );

            return;
        }

        throw new AssertionError(
                "FAIL: " + testName);
    }
}