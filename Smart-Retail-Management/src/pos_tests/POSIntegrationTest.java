package pos_tests;

import discount.DiscountPolicy;
import discount.DiscountType;

import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.SelectedOption;

import product.MenuItem;
import product.DrinkVariant;
import product.DrinkOption;
import product.OptionGroup;
import product.Recipe;
import product.RecipeItem;
import product.RecipeAdjustment;

import payment.CashPayment;
import payment.PaymentMethod;
import payment.PaymentResult;
import payment.PaymentStatus;

import transaction.sale.Sale;
import transaction.sale.SaleItem;

import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;

import receipt.Receipt;
import kitchen.KitchenTicket;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public class POSIntegrationTest {

    private static int passed = 0;

    public static void main(String[] args) {

        // ============== 1. PRODUCT CONFIGURATION ==============

        Recipe recipe = new Recipe(
                "RECIPE-001", "Latte Recipe");

        recipe.addIngredient(new RecipeItem(
                "STOCK-BEANS", bd("20")));

        recipe.addIngredient(new RecipeItem(
                "STOCK-MILK", bd("100")));

        DrinkVariant regular = new DrinkVariant(
                "VAR-001",
                "Regular",
                bd("85"),
                recipe
        );

        MenuItem latte = new MenuItem(
                "PROD-001",
                "LATTE-001",
                "Latte",
                "",
                "CAT-001",
                bd("75"),
                null,
                4
        );

        latte.addVariant(regular);

        DrinkOption extraShot = new DrinkOption(
                "OPT-001",
                "Extra Espresso Shot",
                bd("20"),
                2,
                List.of(
                        new RecipeAdjustment(
                                "STOCK-BEANS", bd("10"))
                )
        );

        OptionGroup extras = new OptionGroup(
                "GROUP-001",
                "Extras",
                0,
                2,
                false,
                List.of(extraShot)
        );

        latte.addOptionGroup(extras);

        // ============== 2. CREATE ORDER ==============

        Order order = new Order(
                "ORDER-001",
                "ORD-001",
                "Mohamed",
                "EMP-001",
                OrderType.TAKEAWAY,
                BigDecimal.ZERO
        );

        OrderItem item = new OrderItem(
                "LINE-001",
                latte,
                bd("2"),
                "Serve hot"
        );

        item.selectVariant(regular);

        item.addOption(
                new SelectedOption(extraShot, 1)
        );

        order.addItem(item);

        check(
                equal(item.calculateUnitPrice(), "105"),
                "Variant price and extra shot"
        );

        check(
                equal(order.calculateSubtotal(), "210"),
                "Order subtotal for two lattes"
        );

        check(
                equal(requirement(
                        item, "STOCK-BEANS"), "60")
                        && equal(requirement(
                        item, "STOCK-MILK"), "200"),
                "Calculate combined ingredient demand"
        );

        // ============== 3. APPLY DISCOUNT ==============

        LocalDate today = LocalDate.now();

        DiscountPolicy policy = new DiscountPolicy(
                "POL-001",
                "Ten EGP Discount",
                DiscountType.FIXED_AMOUNT,
                bd("10"),
                bd("100"),
                today.minusDays(1),
                today.plusDays(1),
                false,
                true
        );

        check(
                policy.isApplicable(order, today),
                "Discount policy is applicable"
        );

        BigDecimal discount =
                policy.calculateDiscount(order);

        order.recordValidatedDiscount(
                policy.getPolicyId(),
                null,
                discount,
                0
        );

        check(
                equal(order.calculateDiscount(), "10")
                        && equal(
                        order.calculateTotal(), "200"),
                "Apply discount and calculate final total"
        );

        // ============== 4. PAYMENT ==============

        PaymentMethod insufficientCash =
                new CashPayment(bd("150"));

        PaymentResult failedPayment =
                insufficientCash.pay(
                        order.calculateTotal());

        check(
                failedPayment.getStatus()
                        == PaymentStatus.DECLINED,
                "Reject insufficient cash payment"
        );

        check(
                order.getStatus() == OrderStatus.DRAFT,
                "Order remains draft before payment confirmation"
        );

        // Prepare immutable sale line

        OrderItem confirmedItem =
                order.getItems().get(0);

        SaleItem saleItem = new SaleItem(
                "SALE-LINE-001",
                confirmedItem.getProduct().getProductId(),
                confirmedItem.getProduct().getName(),
                confirmedItem.getSelectedVariant()
                        .getSizeName(),
                "Extra Espresso Shot",
                confirmedItem.getQuantity(),
                confirmedItem.calculateUnitPrice(),
                order.calculateDiscount(),
                order.calculateTax(),
                bd("70")
        );

        expectException(
                IllegalArgumentException.class,
                () -> new Sale(
                        "SALE-FAILED",
                        "EMP-001",
                        LocalDateTime.now(),
                        "",
                        order.getOrderId(),
                        order.getCustomerId(),
                        "SHIFT-001",
                        List.of(saleItem),
                        failedPayment
                ),
                "Reject sale with declined payment"
        );

        PaymentMethod cash =
                new CashPayment(bd("250"));

        PaymentResult payment =
                cash.pay(order.calculateTotal());

        check(
                payment.getStatus()
                        == PaymentStatus.APPROVED
                        && equal(
                        payment.getChange(), "50"),
                "Approve cash payment with correct change"
        );

        // ============== 5. CREATE SALE ==============

        Sale sale = new Sale(
                "SALE-001",
                "EMP-001",
                LocalDateTime.now(),
                "",
                order.getOrderId(),
                order.getCustomerId(),
                "SHIFT-001",
                List.of(saleItem),
                payment
        );

        check(
                equal(sale.getTotal(), "200")
                        && equal(
                        sale.getNetRevenue(), "200"),
                "Create sale with correct financial totals"
        );

        check(
                equal(sale.getCostOfGoodsSold(), "70"),
                "Preserve recorded cost of goods sold"
        );

        // Simulate successful checkout confirmation

        order.changeStatus(OrderStatus.PAID);

        check(
                order.getStatus() == OrderStatus.PAID
                        && sale.getTotal().compareTo(
                        order.calculateTotal()) == 0,
                "Paid order reconciles with sale"
        );

        // ============== 6. CREATE RECEIPT ==============

        Receipt receipt = new Receipt(
                "REC-001",
                sale,
                order.getOrderNumber(),
                order.getPickupName(),
                "Ahmed",
                "Smart Coffee",
                "Cairo, Egypt",
                "EGP",
                LocalDateTime.now()
        );

        String receiptSnapshot =
                receipt.formatReceipt();

        check(
                equal(receipt.getTotal(), "200")
                        && receipt.getSaleId().equals("SALE-001"),
                "Receipt matches original sale"
        );

        check(
                receiptSnapshot.contains("Latte")
                        && receiptSnapshot.contains(
                        "Extra Espresso Shot")
                        && receiptSnapshot.contains(
                        "Total: 200.00 EGP"),
                "Receipt displays customized purchase"
        );

        // ============== 7. KITCHEN WORKFLOW ==============

        KitchenTicket ticket = new KitchenTicket(
                "TICKET-001",
                order.getOrderId(),
                order.getOrderNumber(),
                order.getPickupName(),
                null,
                LocalDateTime.now()
        );

        check(
                ticket.getStatus() == order.getStatus(),
                "Initial kitchen ticket matches paid order"
        );

        ticket.assignBarista("EMP-003");

        ticket.startPreparation();

        order.changeStatus(OrderStatus.PREPARING);

        check(
                ticket.getStatus() == OrderStatus.PREPARING
                        && order.getStatus()
                        == OrderStatus.PREPARING,
                "Synchronize preparation status"
        );

        ticket.markReady();

        order.changeStatus(OrderStatus.READY);

        check(
                ticket.getStatus() == OrderStatus.READY
                        && order.getStatus()
                        == OrderStatus.READY,
                "Synchronize ready status"
        );

        ticket.markCompleted();

        order.changeStatus(OrderStatus.COMPLETED);

        check(
                ticket.getStatus() == OrderStatus.COMPLETED
                        && order.getStatus()
                        == OrderStatus.COMPLETED,
                "Complete kitchen and order lifecycle"
        );

        // ============== 8. FIRST REFUND ==============

        ReturnService returnService =
                new ReturnService();

        ReturnItem firstReturnItem =
                returnService.calculateReturnItem(
                        saleItem,
                        List.of(),
                        bd("1"),
                        false
                );

        check(
                equal(
                        firstReturnItem.getReturnedQuantity(),
                        "1")
                        && equal(
                        firstReturnItem.getRefundAmount(),
                        "100"),
                "Calculate first latte refund"
        );

        PaymentResult firstRefund =
                cash.refund(
                        firstReturnItem.getRefundAmount(),
                        payment.getReference()
                );

        check(
                firstRefund.getStatus()
                        == PaymentStatus.REFUNDED
                        && firstRefund.getReference().equals(
                        payment.getReference()),
                "Refund references original payment"
        );

        Return firstReturn = new Return(
                "RETURN-001",
                "EMP-001",
                LocalDateTime.now(),
                "",
                sale.getTransactionId(),
                "EMP-MANAGER",
                "Customer requested refund",
                "SHIFT-001",
                List.of(firstReturnItem),
                firstRefund
        );

        check(
                equal(firstReturn.getTotal(), "100")
                        && firstReturn.getOriginalSaleId()
                        .equals(sale.getTransactionId()),
                "Record first return transaction"
        );

        // ============== 9. SECOND REFUND ==============

        ReturnItem secondReturnItem =
                returnService.calculateReturnItem(
                        saleItem,
                        List.of(firstReturnItem),
                        bd("1"),
                        false
                );

        check(
                equal(
                        secondReturnItem.getRefundAmount(),
                        "100"),
                "Calculate remaining latte refund"
        );

        PaymentResult secondRefund =
                cash.refund(
                        secondReturnItem.getRefundAmount(),
                        payment.getReference()
                );

        Return secondReturn = new Return(
                "RETURN-002",
                "EMP-001",
                LocalDateTime.now(),
                "",
                sale.getTransactionId(),
                "EMP-MANAGER",
                "Customer requested second refund",
                "SHIFT-001",
                List.of(secondReturnItem),
                secondRefund
        );

        check(
                equal(secondReturn.getTotal(), "100")
                        && !firstReturnItem.isRestock()
                        && !secondReturnItem.isRestock(),
                "Record second return without restocking drinks"
        );

        BigDecimal totalRefunded =
                firstReturn.getTotal()
                        .add(secondReturn.getTotal());

        check(
                totalRefunded.compareTo(
                        sale.getTotal()) == 0,
                "Cumulative refunds equal original sale"
        );

        expectException(
                IllegalArgumentException.class,
                () -> returnService.calculateReturnItem(
                        saleItem,
                        List.of(
                                firstReturnItem,
                                secondReturnItem
                        ),
                        bd("1"),
                        false
                ),
                "Reject excessive refund quantity"
        );

        check(
                equal(sale.getTotal(), "200")
                        && equal(
                        order.calculateTotal(), "200")
                        && receipt.formatReceipt()
                        .equals(receiptSnapshot),
                "Preserve original sale and receipt history"
        );

        // ============== TEST SUMMARY ==============

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed +
                        " POS INTEGRATION TESTS PASSED"
        );

        System.out.println("\nTRANSACTION SUMMARY:");

        System.out.println(
                "Order subtotal: " +
                        order.calculateSubtotal());

        System.out.println(
                "Discount: " +
                        order.calculateDiscount());

        System.out.println(
                "Sale total: " +
                        sale.getTotal());

        System.out.println(
                "Cash received: " +
                        payment.getReceivedAmount());

        System.out.println(
                "Change: " +
                        payment.getChange());

        System.out.println(
                "First refund: " +
                        firstReturn.getTotal());

        System.out.println(
                "Second refund: " +
                        secondReturn.getTotal());

        System.out.println(
                "Total refunded: " +
                        totalRefunded);

        System.out.println(
                "Final order status: " +
                        order.getStatus());
    }

    private static BigDecimal bd(String value) {

        return new BigDecimal(value);
    }

    private static boolean equal(
            BigDecimal actual,
            String expected) {

        return actual.compareTo(bd(expected)) == 0;
    }

    private static BigDecimal requirement(
            OrderItem item,
            String stockId) {

        for (RecipeItem ingredient
                : item.getRecipeRequirements()) {

            if (ingredient.getStockId().equals(stockId)) {

                return ingredient.getRequiredQuantity();
            }
        }

        return BigDecimal.ZERO;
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
