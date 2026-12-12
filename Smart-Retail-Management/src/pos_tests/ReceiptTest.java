package pos_tests;

import receipt.Receipt;
import payment.CashPayment;
import payment.PaymentResult;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class ReceiptTest {

    public static void main(String[] args) {

        LocalDateTime now =
                LocalDateTime.of(2026, 12, 13, 14, 30);

        SaleItem item = new SaleItem(
                "LINE-001",
                "PROD-001",
                "Cappuccino",
                "Large",
                "Extra milk",
                new BigDecimal("2"),
                new BigDecimal("100"),
                new BigDecimal("20"),
                new BigDecimal("25.20"),
                new BigDecimal("70")
        );

        CashPayment cash =
                new CashPayment(new BigDecimal("250"));

        PaymentResult payment =
                cash.pay(new BigDecimal("205.20"));

        Sale sale = new Sale(
                "SALE-001",
                "EMP-001",
                now,
                "",
                "ORDER-001",
                "CUSTOMER-001",
                "SHIFT-001",
                List.of(item),
                payment
        );

        Receipt receipt = new Receipt(
                "REC-001",
                sale,
                "ORDER-001",
                "Mohamed",
                "Ahmed",
                "Smart Coffee",
                "Cairo, Egypt",
                "EGP",
                now
        );

        String formatted = receipt.formatReceipt();

        // Test 1
        check("Receipt and sale identifiers",
                receipt.getReceiptNumber().equals("REC-001")
                        && receipt.getSaleId().equals("SALE-001")
                        && receipt.getOrderNumber().equals("ORDER-001"));

        // Test 2
        check("Customer and cashier names",
                receipt.getCustomerName().equals("Mohamed")
                        && receipt.getCashierName().equals("Ahmed"));

        // Test 3
        check("Store information",
                receipt.getStoreName().equals("Smart Coffee")
                        && receipt.getStoreAddress().equals("Cairo, Egypt")
                        && receipt.getCurrency().equals("EGP"));

        // Test 4
        check("Receipt financial amounts",
                receipt.getSubtotal()
                        .compareTo(new BigDecimal("200")) == 0
                        && receipt.getDiscount()
                        .compareTo(new BigDecimal("20")) == 0
                        && receipt.getTax()
                        .compareTo(new BigDecimal("25.20")) == 0);

        // Test 5
        check("Receipt total",
                receipt.getTotal()
                        .compareTo(new BigDecimal("205.20")) == 0);

        // Test 6
        check("Payment and change",
                receipt.getPayment().isSuccessful()
                        && receipt.getPayment().getPaymentMethod()
                        .equals("CASH")
                        && receipt.getPayment().getChange()
                        .compareTo(new BigDecimal("44.80")) == 0);

        // Test 7
        check("Formatted product details",
                formatted.contains("Cappuccino")
                        && formatted.contains("Variant: Large")
                        && formatted.contains("Options: Extra milk")
                        && formatted.contains("Quantity: 2"));

        // Test 8
        check("Formatted date and money",
                formatted.contains("13/12/2026 14:30")
                        && formatted.contains("Total: 205.20 EGP")
                        && formatted.contains("Change: 44.80 EGP"));

        // Test 9
        Receipt guestReceipt = new Receipt(
                "REC-002", sale, "ORDER-001",
                null, "Ahmed", "Smart Coffee",
                "Cairo, Egypt", "EGP", now
        );

        check("Default guest name",
                guestReceipt.getCustomerName().equals("Guest"));

        // Test 10
        boolean exceptionCaught = false;

        try {
            receipt.getItems().clear();
        } catch (UnsupportedOperationException e) {
            exceptionCaught = true;
        }

        check("Receipt items are unmodifiable",
                exceptionCaught);

        // Test 11
        exceptionCaught = false;

        try {
            new Receipt(
                    "REC-003", null, "ORDER-001",
                    "Mohamed", "Ahmed", "Smart Coffee",
                    "Cairo, Egypt", "EGP", now
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject missing sale", exceptionCaught);

        // Test 12
        exceptionCaught = false;

        try {
            new Receipt(
                    "", sale, "ORDER-001",
                    "Mohamed", "Ahmed", "Smart Coffee",
                    "Cairo, Egypt", "EGP", now
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject missing receipt ID", exceptionCaught);

        System.out.println("------------------------------");
        System.out.println("ALL 12 RECEIPT TESTS PASSED");

        System.out.println();
        System.out.println("GENERATED RECEIPT:");
        System.out.println(formatted);
    }

    private static void check(String testName,
                              boolean condition) {

        if (!condition) {
            throw new AssertionError("FAILED: " + testName);
        }

        System.out.println("PASS: " + testName);
    }
}