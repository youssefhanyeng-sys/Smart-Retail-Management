package pos_tests;

import payment.*;
import java.math.BigDecimal;

public class PaymentTest {

    public static void main(String[] args) {

        BigDecimal amount = new BigDecimal("150");

        // Test 1: Cash payment with change
        PaymentMethod cash =
                new CashPayment(new BigDecimal("200"));

        PaymentResult result = cash.pay(amount);

        check("Cash payment with change",
                result.getStatus() == PaymentStatus.APPROVED
                        && result.getChange().compareTo(
                        new BigDecimal("50")) == 0);

        // Test 2: Exact cash payment
        cash = new CashPayment(new BigDecimal("150"));

        result = cash.pay(amount);

        check("Exact cash payment",
                result.getStatus() == PaymentStatus.APPROVED
                        && result.getChange().signum() == 0);

        // Test 3: Insufficient cash
        cash = new CashPayment(new BigDecimal("100"));

        result = cash.pay(amount);

        check("Insufficient cash",
                result.getStatus() == PaymentStatus.DECLINED);

        // Test 4: Successful card payment
        PaymentMethod card =
                new CardPayment("CARD-001", true);

        result = card.pay(amount);

        check("Successful card payment",
                result.getStatus() == PaymentStatus.APPROVED
                        && result.getChange().signum() == 0);

        // Test 5: Declined card payment
        card = new CardPayment("CARD-002", false);

        result = card.pay(amount);

        check("Declined card payment",
                result.getStatus() == PaymentStatus.DECLINED);

        // Test 6: Missing card reference
        card = new CardPayment(null, true);

        result = card.pay(amount);

        check("Missing card reference",
                result.getStatus() == PaymentStatus.DECLINED);

        // Test 7: Successful digital wallet payment
        PaymentMethod wallet =
                new DigitalWalletPayment(
                        "Vodafone Cash", "WALLET-001", true);

        result = wallet.pay(amount);

        check("Successful wallet payment",
                result.getStatus() == PaymentStatus.APPROVED
                        && result.getChange().signum() == 0);

        // Test 8: Declined digital wallet payment
        wallet = new DigitalWalletPayment(
                "Vodafone Cash", "WALLET-002", false);

        result = wallet.pay(amount);

        check("Declined wallet payment",
                result.getStatus() == PaymentStatus.DECLINED);

        // Test 9: Cash refund
        cash = new CashPayment(BigDecimal.ZERO);

        result = cash.refund(
                new BigDecimal("50"), "CASH-001");

        check("Cash refund",
                result.getStatus() == PaymentStatus.REFUNDED
                        && result.isSuccessful());

        // Test 10: Successful card refund
        card = new CardPayment("CARD-001", true);

        result = card.refund(
                new BigDecimal("50"), "CARD-001");

        check("Successful card refund",
                result.getStatus() == PaymentStatus.REFUNDED);

        // Test 11: Declined wallet refund
        result = wallet.refund(
                new BigDecimal("50"), "WALLET-001");

        check("Declined wallet refund",
                result.getStatus() == PaymentStatus.DECLINED);

        // Test 12: Invalid payment amount
        boolean exceptionCaught = false;

        try {
            cash.pay(new BigDecimal("-50"));
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Negative payment amount", exceptionCaught);

        System.out.println("------------------------------");
        System.out.println("ALL 12 PAYMENT TESTS PASSED");
    }

    private static void check(String testName,
                              boolean condition) {

        if (!condition) {
            throw new AssertionError("FAILED: " + testName);
        }

        System.out.println("PASS: " + testName);
    }
}