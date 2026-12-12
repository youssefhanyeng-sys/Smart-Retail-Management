package pos_tests;

import payment.CashPayment;
import payment.PaymentResult;
import transaction.Transaction;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import transaction.returns.Return;
import transaction.returns.ReturnItem;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;

public class TransactionTest {

    public static void main(String[] args) {

        LocalDateTime now = LocalDateTime.now();

        // Create the first sale item
        SaleItem cappuccino = new SaleItem(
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

        // Create the second sale item
        SaleItem espresso = new SaleItem(
                "LINE-002",
                "PROD-002",
                "Espresso",
                "Regular",
                "",
                BigDecimal.ONE,
                new BigDecimal("60"),
                BigDecimal.ZERO,
                new BigDecimal("8.40"),
                new BigDecimal("20")
        );

        // Test 1
        check("Sale item net amount",
                cappuccino.getNetAmount()
                        .compareTo(new BigDecimal("180")) == 0);

        // Test 2
        check("Sale item refundable amount",
                cappuccino.getRefundableAmount()
                        .compareTo(new BigDecimal("205.20")) == 0);

        // Create the original mutable list
        List<SaleItem> saleItems = new ArrayList<>();

        saleItems.add(cappuccino);
        saleItems.add(espresso);

        // Create successful cash payment
        CashPayment cash =
                new CashPayment(new BigDecimal("300"));

        PaymentResult payment =
                cash.pay(new BigDecimal("273.60"));

        // Create the completed sale
        Sale sale = new Sale(
                "SALE-001",
                "EMP-001",
                now,
                "Test sale",
                "ORDER-001",
                "CUSTOMER-001",
                "SHIFT-001",
                saleItems,
                payment
        );

        // Test 3
        check("Sale gross amount, discount and tax",
                sale.getGrossAmount()
                        .compareTo(new BigDecimal("260")) == 0
                        && sale.getDiscount()
                        .compareTo(new BigDecimal("20")) == 0
                        && sale.getTaxAmount()
                        .compareTo(new BigDecimal("33.60")) == 0);

        // Test 4
        check("Sale total",
                sale.getTotal()
                        .compareTo(new BigDecimal("273.60")) == 0);

        // Test 5
        check("Sale net revenue",
                sale.getNetRevenue()
                        .compareTo(new BigDecimal("240")) == 0);

        // Test 6
        check("Cost of goods sold",
                sale.getCostOfGoodsSold()
                        .compareTo(new BigDecimal("90")) == 0);

        // Test 7
        check("Cash change",
                sale.getPayment().getChange()
                        .compareTo(new BigDecimal("26.40")) == 0);

        // Create a partial return item
        ReturnItem returnedCappuccino = new ReturnItem(
                cappuccino.getSaleLineId(),
                BigDecimal.ONE,
                new BigDecimal("90"),
                new BigDecimal("12.60"),
                false
        );

        // Test 8
        check("Return item refund amount",
                returnedCappuccino.getRefundAmount()
                        .compareTo(new BigDecimal("102.60")) == 0);

        List<ReturnItem> returnItems = new ArrayList<>();

        returnItems.add(returnedCappuccino);

        // Create successful simulated refund
        PaymentResult refund = cash.refund(
                new BigDecimal("102.60"),
                payment.getReference()
        );

        // Create the completed return
        Return returnTransaction = new Return(
                "RETURN-001",
                "EMP-001",
                now,
                "Test return",
                sale.getTransactionId(),
                "MGR-001",
                "Incorrect order",
                "SHIFT-001",
                returnItems,
                refund
        );

        // Test 9
        check("Return total",
                returnTransaction.getTotal()
                        .compareTo(new BigDecimal("102.60")) == 0);

        // Test 10
        check("Original sale remains unchanged",
                sale.getTotal()
                        .compareTo(new BigDecimal("273.60")) == 0
                        && cappuccino.getQuantity()
                        .compareTo(new BigDecimal("2")) == 0
                        && returnTransaction.getOriginalSaleId()
                        .equals(sale.getTransactionId()));

        // Test 11: Polymorphism
        List<Transaction> transactions = new ArrayList<>();

        transactions.add(sale);
        transactions.add(returnTransaction);

        BigDecimal netCollected = BigDecimal.ZERO;

        for (Transaction transaction : transactions) {

            if (transaction.getTransactionType().equals("SALE")) {
                netCollected = netCollected.add(
                        transaction.getTotal());
            }

            else if (transaction.getTransactionType()
                    .equals("RETURN")) {

                netCollected = netCollected.subtract(
                        transaction.getTotal());
            }
        }

        check("Transaction polymorphism",
                netCollected.compareTo(
                        new BigDecimal("171.00")) == 0);

        // Test 12: Defensive copying of sale items
        saleItems.clear();

        check("Sale defensive copy",
                sale.getItems().size() == 2);

        // Test 13: Defensive copying of return items
        returnItems.clear();

        check("Return defensive copy",
                returnTransaction.getItems().size() == 1);

        // Test 14: Unmodifiable sale list
        boolean exceptionCaught = false;

        try {
            sale.getItems().clear();
        } catch (UnsupportedOperationException e) {
            exceptionCaught = true;
        }

        check("Sale list is unmodifiable", exceptionCaught);

        // Test 15: Unmodifiable return list
        exceptionCaught = false;

        try {
            returnTransaction.getItems().clear();
        } catch (UnsupportedOperationException e) {
            exceptionCaught = true;
        }

        check("Return list is unmodifiable", exceptionCaught);

        // Test 16: Empty sale
        exceptionCaught = false;

        try {
            new Sale(
                    "SALE-002", "EMP-001", now, "",
                    "ORDER-002", null, null,
                    List.of(), payment
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject empty sale", exceptionCaught);

        // Test 17: Incorrect payment amount
        exceptionCaught = false;

        try {
            PaymentResult wrongPayment =
                    cash.pay(new BigDecimal("100"));

            new Sale(
                    "SALE-003", "EMP-001", now, "",
                    "ORDER-003", null, null,
                    List.of(cappuccino, espresso),
                    wrongPayment
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject mismatched payment amount",
                exceptionCaught);

        // Test 18: Duplicate sale lines
        exceptionCaught = false;

        try {
            new Sale(
                    "SALE-004", "EMP-001", now, "",
                    "ORDER-004", null, null,
                    List.of(cappuccino, cappuccino),
                    payment
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject duplicate sale lines", exceptionCaught);

        // Test 19: Invalid returned quantity
        exceptionCaught = false;

        try {
            new ReturnItem(
                    "LINE-001",
                    BigDecimal.ZERO,
                    new BigDecimal("90"),
                    new BigDecimal("12.60"),
                    false
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject invalid returned quantity",
                exceptionCaught);

        // Test 20: Incorrect refund amount
        exceptionCaught = false;

        try {
            PaymentResult wrongRefund = cash.refund(
                    new BigDecimal("50"),
                    payment.getReference()
            );

            new Return(
                    "RETURN-002", "EMP-001", now, "",
                    sale.getTransactionId(),
                    "MGR-001", "Test refund", null,
                    List.of(returnedCappuccino),
                    wrongRefund
            );
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject mismatched refund amount",
                exceptionCaught);

        System.out.println("------------------------------");
        System.out.println("ALL 20 TRANSACTION TESTS PASSED");
    }

    private static void check(String testName,
                              boolean condition) {

        if (!condition) {
            throw new AssertionError("FAILED: " + testName);
        }

        System.out.println("PASS: " + testName);
    }
}
