package pos_tests;

import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.SelectedOption;

import product.UnitProduct;
import product.MenuItem;
import product.DrinkVariant;
import product.DrinkOption;
import product.OptionGroup;
import product.Recipe;
import product.RecipeItem;

import java.math.BigDecimal;
import java.util.List;

public class OrderTest {

    private static int passed = 0;

    public static void main(String[] args) {

        testRetailOrder();
        testCancellation();
        testDineInOrder();
        testKitchenOrder();

        System.out.println("------------------------------");

        System.out.println(
                "ALL " + passed + " ORDER TESTS PASSED"
        );
    }

    private static void testRetailOrder() {

        UnitProduct mug = createMug();

        Order order = createOrder(
                "001", OrderType.TAKEAWAY, "14");

        // Initial order

        check(
                order.getStatus() == OrderStatus.DRAFT
                        && order.getItems().isEmpty()
                        && order.getPaidAt() == null
                        && order.getCompletedAt() == null,
                "Initial draft order"
        );

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(OrderStatus.PAID),
                "Reject payment of empty order"
        );

        OrderItem item = new OrderItem(
                "LINE-001", mug, bd("2"), ""
        );

        order.addItem(item);

        check(
                equal(order.calculateSubtotal(), "200"),
                "Calculate order subtotal"
        );

        // Defensive copying

        item.setQuantity(bd("9"));

        check(
                equal(order.calculateSubtotal(), "200"),
                "Protect order from original item changes"
        );

        expectException(
                UnsupportedOperationException.class,
                () -> order.getItems().clear(),
                "Order items list is unmodifiable"
        );

        OrderItem externalCopy = order.getItems().get(0);

        externalCopy.setQuantity(bd("7"));

        check(
                equal(order.calculateSubtotal(), "200"),
                "Protect order from returned item changes"
        );

        expectException(
                IllegalArgumentException.class,
                () -> order.addItem(item),
                "Reject duplicate order line"
        );

        expectException(
                IllegalArgumentException.class,
                () -> order.addItem(null),
                "Reject missing order item"
        );

        // Discount and tax

        order.recordValidatedDiscount(
                "POL-001",
                "EMP-MANAGER",
                bd("20"),
                0
        );

        check(
                equal(order.calculateDiscount(), "20")
                        && equal(
                        order.getApprovedDiscount(), "20")
                        && order.getDiscountPolicyId()
                        .equals("POL-001")
                        && order.getDiscountApproverId()
                        .equals("EMP-MANAGER"),
                "Record discount and approval information"
        );

        check(
                equal(order.calculateTax(), "25.20"),
                "Calculate tax after discount"
        );

        check(
                equal(order.calculateTotal(), "205.20"),
                "Calculate final order total"
        );

        expectException(
                IllegalArgumentException.class,
                () -> order.recordValidatedDiscount(
                        "POL-002",
                        "EMP-MANAGER",
                        bd("300"),
                        0
                ),
                "Reject excessive discount"
        );

        expectException(
                IllegalArgumentException.class,
                () -> order.updateQuantity(
                        "LINE-001", bd("1.5")),
                "Reject invalid quantity update"
        );

        check(
                equal(order.calculateDiscount(), "20")
                        && equal(
                        order.calculateSubtotal(), "200"),
                "Preserve order after rejected update"
        );

        order.updateQuantity("LINE-001", bd("3"));

        check(
                equal(order.calculateSubtotal(), "300")
                        && equal(
                        order.calculateDiscount(), "0")
                        && order.getDiscountApproverId() == null,
                "Quantity update invalidates discount"
        );

        OrderItem replacement = order.getItems().get(0);

        replacement.setQuantity(bd("1"));

        order.recordValidatedDiscount(
                "POL-001", null, bd("10"), 0
        );

        order.replaceItem(replacement);

        check(
                equal(order.calculateSubtotal(), "100")
                        && equal(
                        order.calculateDiscount(), "0"),
                "Replace order item and invalidate discount"
        );

        order.recordValidatedDiscount(
                "POL-001", null, bd("10"), 0
        );

        order.removeItem("LINE-001");

        check(
                order.getItems().isEmpty()
                        && equal(order.calculateDiscount(), "0"),
                "Remove item and invalidate discount"
        );

        expectException(
                IllegalArgumentException.class,
                () -> order.removeItem("UNKNOWN"),
                "Reject missing order line"
        );

        order.addItem(replacement);

        // Customer and table information

        order.setCustomerName("Mohamed");
        order.setCustomerNotes("Please prepare carefully");

        order.recordValidatedDiscount(
                "POL-001", null, bd("10"), 0
        );

        order.setCustomerId("CUS-001");

        check(
                order.getPickupName().equals("Mohamed")
                        && order.getCustomerId()
                        .equals("CUS-001")
                        && order.getCustomerNotes()
                        .equals("Please prepare carefully")
                        && equal(
                        order.calculateDiscount(), "0"),
                "Update customer and invalidate discount"
        );

        expectException(
                IllegalArgumentException.class,
                () -> order.setTableSessionId("TABLE-001"),
                "Reject table session for takeaway"
        );

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(OrderStatus.READY),
                "Reject skipping draft lifecycle"
        );

        // Price revalidation

        mug.setPrice(bd("110"));

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(OrderStatus.PAID),
                "Reject payment with changed catalog price"
        );

        check(
                order.getStatus() == OrderStatus.DRAFT
                        && order.getPaidAt() == null,
                "Failed payment validation preserves draft"
        );

        mug.setPrice(bd("100"));

        // Simulated paid transition

        order.changeStatus(OrderStatus.PAID);

        check(
                order.getStatus() == OrderStatus.PAID
                        && order.getPaidAt() != null
                        && equal(
                        order.calculateTotal(), "114.00"),
                "Mark valid retail order paid"
        );

        // Protect paid orders

        expectException(
                IllegalStateException.class,
                () -> order.addItem(item),
                "Reject adding item after payment"
        );

        expectException(
                IllegalStateException.class,
                () -> order.removeItem("LINE-001"),
                "Reject removing item after payment"
        );

        expectException(
                IllegalStateException.class,
                () -> order.updateQuantity(
                        "LINE-001", bd("5")),
                "Reject quantity update after payment"
        );

        expectException(
                IllegalStateException.class,
                () -> order.replaceItem(replacement),
                "Reject replacing item after payment"
        );

        expectException(
                IllegalStateException.class,
                () -> order.setCustomerName("Another Customer"),
                "Reject changing customer after payment"
        );

        expectException(
                IllegalStateException.class,
                () -> order.recordValidatedDiscount(
                        "POL-002", null, bd("5"), 0),
                "Reject discount changes after payment"
        );

        expectException(
                IllegalStateException.class,
                order::cancel,
                "Reject cancelling paid order"
        );

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(
                        OrderStatus.PREPARING),
                "Retail order does not require preparation"
        );

        order.changeStatus(OrderStatus.COMPLETED);

        check(
                order.getStatus() == OrderStatus.COMPLETED
                        && order.getCompletedAt() != null,
                "Complete retail order directly"
        );

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(OrderStatus.DRAFT),
                "Reject reopening completed order"
        );
    }

    private static void testCancellation() {

        Order order = createOrder(
                "002", OrderType.TAKEAWAY, "0");

        order.cancel();

        check(
                order.getStatus() == OrderStatus.CANCELLED
                        && order.getPaidAt() == null,
                "Cancel draft order"
        );

        expectException(
                IllegalStateException.class,
                () -> order.setCustomerName("Ahmed"),
                "Reject modification of cancelled order"
        );
    }

    private static void testDineInOrder() {

        Order order = createOrder(
                "003", OrderType.DINE_IN, "0");

        order.addItem(new OrderItem(
                "LINE-002",
                createMug(),
                bd("1"),
                ""
        ));

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(OrderStatus.PAID),
                "Dine-in order requires table session"
        );

        order.setTableSessionId("SESSION-001");

        order.changeStatus(OrderStatus.PAID);

        check(
                order.getStatus() == OrderStatus.PAID
                        && order.getTableSessionId()
                        .equals("SESSION-001"),
                "Pay dine-in order with table session"
        );
    }

    private static void testKitchenOrder() {

        Recipe recipe = new Recipe(
                "REC-001", "Cappuccino Recipe");

        recipe.addIngredient(new RecipeItem(
                "STOCK-BEANS", bd("20")));

        DrinkVariant large = new DrinkVariant(
                "VAR-001",
                "Large",
                bd("100"),
                recipe
        );

        MenuItem cappuccino = new MenuItem(
                "PROD-002",
                "CAP-001",
                "Cappuccino",
                "",
                "CAT-002",
                bd("85"),
                null,
                4
        );

        cappuccino.addVariant(large);

        DrinkOption extraShot = new DrinkOption(
                "OPT-001",
                "Extra Espresso Shot",
                bd("20"),
                2,
                List.of()
        );

        OptionGroup extras = new OptionGroup(
                "GROUP-001",
                "Extras",
                0,
                2,
                false,
                List.of(extraShot)
        );

        cappuccino.addOptionGroup(extras);

        OrderItem drink = new OrderItem(
                "LINE-003",
                cappuccino,
                bd("2"),
                "Serve hot"
        );

        Order order = createOrder(
                "004", OrderType.TAKEAWAY, "0");

        order.addItem(drink);

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(OrderStatus.PAID),
                "Reject payment without required variant"
        );

        drink.selectVariant(large);

        drink.addOption(
                new SelectedOption(extraShot, 1)
        );

        order.replaceItem(drink);

        drink.removeOption("OPT-001");

        OrderItem returnedCopy = order.getItems().get(0);

        returnedCopy.removeOption("OPT-001");

        check(
                order.getItems().get(0)
                        .getOptions().size() == 1
                        && equal(
                        order.calculateSubtotal(), "240"),
                "Defensive copy protects drink options"
        );

        order.changeStatus(OrderStatus.PAID);

        check(
                order.getStatus() == OrderStatus.PAID
                        && order.requiresPreparation(),
                "Paid drink order requires preparation"
        );

        expectException(
                IllegalStateException.class,
                () -> order.changeStatus(
                        OrderStatus.COMPLETED),
                "Reject completing unprepared drink order"
        );

        order.changeStatus(OrderStatus.PREPARING);

        check(
                order.getStatus() == OrderStatus.PREPARING,
                "Start order preparation"
        );

        order.changeStatus(OrderStatus.READY);

        check(
                order.getStatus() == OrderStatus.READY,
                "Mark prepared order ready"
        );

        order.changeStatus(OrderStatus.COMPLETED);

        check(
                order.getStatus() == OrderStatus.COMPLETED
                        && order.getCompletedAt() != null
                        && equal(
                        order.calculateTotal(), "240"),
                "Complete prepared drink order"
        );
    }

    private static UnitProduct createMug() {

        return new UnitProduct(
                "PROD-001",
                "MUG-001",
                "Coffee Mug",
                "",
                "CAT-001",
                bd("100"),
                null,
                "STOCK-MUG"
        );
    }

    private static Order createOrder(
            String id,
            OrderType type,
            String taxRate) {

        return new Order(
                "ORDER-" + id,
                "ORD-" + id,
                "Guest",
                "EMP-001",
                type,
                bd(taxRate)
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
