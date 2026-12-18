
package pos_tests;

import receipt.Receipt;
import payment.CashPayment;
import payment.PaymentResult;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;
import util.IdGenerator.Category;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public class ReceiptTest {

    public static void main(String[] args) {

        IdGenerator idGenerator = new IdGenerator();

        int saleLineId = idGenerator.nextId(Category.TRANSACTION_LINE);
        int productId = idGenerator.nextId(Category.PRODUCT);
        int saleId = idGenerator.nextId(Category.TRANSACTION);
        int employeeId = idGenerator.nextId(Category.EMPLOYEE);
        int orderId = idGenerator.nextId(Category.ORDER);
        int customerId = idGenerator.nextId(Category.CUSTOMER);
        int shiftId = idGenerator.nextId(Category.SHIFT);
        int receiptId = idGenerator.nextId(Category.RECEIPT);

        LocalDateTime now =
                LocalDateTime.of(2026, 12, 13, 14, 30);

        SaleItem item = new SaleItem(
                saleLineId,
                productId,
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
                saleId,
                employeeId,
                now,
                orderId,
                customerId,
                shiftId,
                List.of(item),
                payment
        );

        Receipt receipt = new Receipt(
                receiptId,
                sale,
                orderId,
                "Mohamed",
                "Ahmed",
                "Smart Coffee",
                "Cairo, Egypt",
                "EGP",
                now
        );

        String formatted = receipt.formatReceipt();

        check("Receipt and sale identifiers",
                receipt.getReceiptNumber() == receiptId
                        && receipt.getSaleId() == saleId
                        && receipt.getOrderNumber() == orderId);

        check("Customer and cashier names",
                receipt.getCustomerName().equals("Mohamed")
                        && receipt.getCashierName().equals("Ahmed"));

        check("Store information",
                receipt.getStoreName().equals("Smart Coffee")
                        && receipt.getStoreAddress().equals("Cairo, Egypt")
                        && receipt.getCurrency().equals("EGP"));

        check("Receipt financial amounts",
                receipt.getSubtotal()
                        .compareTo(new BigDecimal("200")) == 0
                        && receipt.getDiscount()
                        .compareTo(new BigDecimal("20")) == 0
                        && receipt.getTax()
                        .compareTo(new BigDecimal("25.20")) == 0);

        check("Receipt total",
                receipt.getTotal()
                        .compareTo(new BigDecimal("205.20")) == 0);

        check("Payment and change",
                receipt.getPayment().isSuccessful()
                        && receipt.getPayment().getPaymentMethod()
                        .equals("CASH")
                        && receipt.getPayment().getChange()
                        .compareTo(new BigDecimal("44.80")) == 0);

        check("Formatted product details",
                formatted.contains("Cappuccino")
                        && formatted.contains("Variant: Large")
                        && formatted.contains("Options: Extra milk")
                        && formatted.contains("Quantity: 2"));

        check("Formatted date and money",
                formatted.contains("13/12/2026 14:30")
                        && formatted.contains("Total: 205.20 EGP")
                        && formatted.contains("Change: 44.80 EGP"));

        Receipt guestReceipt = new Receipt(
                idGenerator.nextId(Category.RECEIPT),
                sale,
                orderId,
                null,
                "Ahmed",
                "Smart Coffee",
                "Cairo, Egypt",
                "EGP",
                now
        );

        check("Default guest name",
                guestReceipt.getCustomerName().equals("Guest"));

        boolean exceptionCaught = false;

        try {
            receipt.getItems().clear();
        } catch (UnsupportedOperationException e) {
            exceptionCaught = true;
        }

        check("Receipt items are unmodifiable",
                exceptionCaught);

        exceptionCaught = false;

        try {
            new Receipt(
                    idGenerator.nextId(Category.RECEIPT),
                    null,
                    orderId,
                    "Mohamed",
                    "Ahmed",
                    "Smart Coffee",
                    "Cairo, Egypt",
                    "EGP",
                    now
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject missing sale", exceptionCaught);

        exceptionCaught = false;

        try {
            new Receipt(
                    0,
                    sale,
                    orderId,
                    "Mohamed",
                    "Ahmed",
                    "Smart Coffee",
                    "Cairo, Egypt",
                    "EGP",
                    now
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
