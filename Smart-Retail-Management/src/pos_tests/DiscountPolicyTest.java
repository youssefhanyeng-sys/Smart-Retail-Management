package pos_tests;

import discount.DiscountPolicy;
import discount.DiscountType;

import java.math.BigDecimal;
import java.time.LocalDate;

public class DiscountPolicyTest {

    public static void main(String[] args) {

        LocalDate validFrom = LocalDate.of(2026, 12, 1);
        LocalDate validTo = LocalDate.of(2026, 12, 31);
        LocalDate today = LocalDate.of(2026, 12, 13);

        // Create percentage discount policy
        DiscountPolicy percentage = new DiscountPolicy(
                "DISC-001",
                "Student discount",
                DiscountType.PERCENTAGE,
                new BigDecimal("10"),
                new BigDecimal("100"),
                validFrom,
                validTo,
                false,
                true
        );

        // Create fixed discount policy
        DiscountPolicy fixed = new DiscountPolicy(
                "DISC-002",
                "Special promotion",
                DiscountType.FIXED_AMOUNT,
                new BigDecimal("50"),
                BigDecimal.ZERO,
                validFrom,
                validTo,
                true,
                true
        );

        // Test 1
        check("Percentage discount calculation",
                percentage.calculateDiscountForSubtotal(
                                new BigDecimal("250"))
                        .compareTo(new BigDecimal("25")) == 0);

        // Test 2
        check("Fixed discount calculation",
                fixed.calculateDiscountForSubtotal(
                                new BigDecimal("250"))
                        .compareTo(new BigDecimal("50")) == 0);

        // Test 3
        check("Discount capped at subtotal",
                fixed.calculateDiscountForSubtotal(
                                new BigDecimal("30"))
                        .compareTo(new BigDecimal("30")) == 0);

        // Test 4
        check("Preserve intermediate decimal precision",
                percentage.calculateDiscountForSubtotal(
                                new BigDecimal("100.05"))
                        .compareTo(new BigDecimal("10.005")) == 0);

        // Test 5
        check("Valid active policy",
                percentage.isApplicableToSubtotal(
                        new BigDecimal("250"), today, false));

        // Test 6
        check("First validity date included",
                percentage.isApplicableToSubtotal(
                        new BigDecimal("250"), validFrom, false));

        // Test 7
        check("Last validity date included",
                percentage.isApplicableToSubtotal(
                        new BigDecimal("250"), validTo, false));

        // Test 8
        check("Reject policy before starting date",
                !percentage.isApplicableToSubtotal(
                        new BigDecimal("250"),
                        validFrom.minusDays(1),
                        false));

        // Test 9
        check("Reject expired policy",
                !percentage.isApplicableToSubtotal(
                        new BigDecimal("250"),
                        validTo.plusDays(1),
                        false));

        // Test 10
        check("Minimum order boundary",
                percentage.isApplicableToSubtotal(
                        new BigDecimal("100"), today, false));

        // Test 11
        check("Reject subtotal below minimum",
                !percentage.isApplicableToSubtotal(
                        new BigDecimal("99.99"), today, false));

        // Test 12
        check("Manager approval requirement",
                fixed.isRequiresApproval()
                        && !percentage.isRequiresApproval());

        // Test 13
        percentage.deactivate();

        check("Reject deactivated policy",
                !percentage.isActive()
                        && !percentage.isApplicableToSubtotal(
                        new BigDecimal("250"), today, false));

        // Create loyalty reward policy
        DiscountPolicy loyalty = new DiscountPolicy(
                "DISC-003",
                "Loyalty reward",
                DiscountType.LOYALTY_REWARD,
                new BigDecimal("20"),
                BigDecimal.ZERO,
                validFrom,
                validTo,
                false,
                true
        );

        // Test 14
        check("Reject loyalty reward without customer",
                !loyalty.isApplicableToSubtotal(
                        new BigDecimal("250"), today, false));

        // Test 15
        check("Loyalty customer basic eligibility",
                loyalty.isApplicableToSubtotal(
                        new BigDecimal("250"), today, true));

        // Test 16
        boolean exceptionCaught = false;

        try {
            loyalty.calculateDiscountForSubtotal(
                    new BigDecimal("250"));

        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Block unimplemented loyalty calculation",
                exceptionCaught);

        // Test 17
        exceptionCaught = false;

        try {
            new DiscountPolicy(
                    "DISC-004",
                    "Invalid percentage",
                    DiscountType.PERCENTAGE,
                    new BigDecimal("120"),
                    BigDecimal.ZERO,
                    validFrom,
                    validTo,
                    false,
                    true
            );

        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject percentage above 100",
                exceptionCaught);

        // Test 18
        exceptionCaught = false;

        try {
            new DiscountPolicy(
                    "DISC-005",
                    "Invalid dates",
                    DiscountType.FIXED_AMOUNT,
                    new BigDecimal("50"),
                    BigDecimal.ZERO,
                    validTo,
                    validFrom,
                    false,
                    true
            );

        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject invalid validity period",
                exceptionCaught);

        // Test 19
        exceptionCaught = false;

        try {
            fixed.calculateDiscountForSubtotal(
                    new BigDecimal("-100"));

        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject negative subtotal",
                exceptionCaught);

        // Test 20
        check("Zero subtotal produces zero discount",
                fixed.calculateDiscountForSubtotal(
                        BigDecimal.ZERO).signum() == 0);

        System.out.println("------------------------------");
        System.out.println("ALL 20 DISCOUNT POLICY TESTS PASSED");
    }

    private static void check(String testName,
                              boolean condition) {

        if (!condition) {
            throw new AssertionError("FAILED: " + testName);
        }

        System.out.println("PASS: " + testName);
    }
}
