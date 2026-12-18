package pos_tests;

import discount.DiscountPolicy;
import discount.DiscountType;
import kitchen.KitchenTicket;
import order.Order;
import order.OrderType;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

public class IntegerIdMigrationTest {

    private static int passed = 0;

    public static void main(String[] args) {

        IdGenerator ids = new IdGenerator();

        int orderId = ids.nextId(IdGenerator.Category.ORDER);
        int nextOrderId = ids.nextId(IdGenerator.Category.ORDER);
        int cashierId = ids.nextId(IdGenerator.Category.EMPLOYEE);
        int customerId = ids.nextId(IdGenerator.Category.CUSTOMER);
        int tableSessionId = ids.nextId(IdGenerator.Category.TABLE_SESSION);

        check("Shared generator issues positive unique order IDs",
                orderId > 0 && nextOrderId > orderId && cashierId > 0);

        // Reconstruct the counters using the shared generator's snapshot API.
        IdGenerator restored = new IdGenerator(ids.snapshot());
        check("Restored generator continues the order counter",
                restored.nextId(IdGenerator.Category.ORDER) > nextOrderId);

        Order order = new Order(orderId, orderId, "Guest", cashierId,
                OrderType.TAKEAWAY, BigDecimal.ZERO);

        check("Order stores integer IDs and zero optional IDs",
                order.getOrderId() == orderId
                        && order.getOrderNumber() == orderId
                        && order.getCashierId() == cashierId
                        && order.getCustomerId() == 0
                        && order.getTableSessionId() == 0
                        && order.getDiscountPolicyId() == 0
                        && order.getDiscountApproverId() == 0);

        reject("Reject zero order ID", () ->
                new Order(0, 1, "Guest", cashierId,
                        OrderType.TAKEAWAY, BigDecimal.ZERO));

        reject("Reject negative order number", () ->
                new Order(orderId, -1, "Guest", cashierId,
                        OrderType.TAKEAWAY, BigDecimal.ZERO));

        reject("Reject zero cashier ID", () ->
                new Order(orderId, orderId, "Guest", 0,
                        OrderType.TAKEAWAY, BigDecimal.ZERO));

        reject("Reject negative customer ID", () -> order.setCustomerId(-1));

        order.setCustomerId(customerId);
        check("Attach numeric customer ID", order.getCustomerId() == customerId);

        order.setCustomerId(0);
        check("Zero explicitly removes the registered customer",
                order.getCustomerId() == 0);

        reject("Reject negative table session ID",
                () -> order.setTableSessionId(-1));

        Order dineIn = new Order(nextOrderId, nextOrderId, "Guest", cashierId,
                OrderType.DINE_IN, BigDecimal.ZERO);
        dineIn.setTableSessionId(tableSessionId);
        check("Dine-in accepts a numeric table session",
                dineIn.getTableSessionId() == tableSessionId);

        dineIn.setTableSessionId(0);
        check("Zero clears the table session", dineIn.getTableSessionId() == 0);

        reject("Reject zero discount policy ID", () ->
                new DiscountPolicy(0, "Test", DiscountType.FIXED_AMOUNT,
                        BigDecimal.ZERO, BigDecimal.ZERO,
                        LocalDate.now(), LocalDate.now(), false, true));

        reject("Reject negative discount approver",
                () -> order.recordValidatedDiscount(1, -1,
                        BigDecimal.ZERO, 0));

        order.recordValidatedDiscount(1, 0, BigDecimal.ZERO, 0);
        check("Zero represents a discount without an approver",
                order.getDiscountPolicyId() == 1
                        && order.getDiscountApproverId() == 0);

        order.removeDiscount();
        check("Removing discount clears both numeric IDs",
                order.getDiscountPolicyId() == 0
                        && order.getDiscountApproverId() == 0);

        int ticketId = ids.nextId(IdGenerator.Category.KITCHEN_TICKET);

        reject("Reject negative kitchen table number", () ->
                new KitchenTicket(ticketId, orderId, orderId,
                        "Guest", -1, LocalDateTime.now()));

        reject("Reject zero kitchen ticket ID", () ->
                new KitchenTicket(0, orderId, orderId,
                        "Guest", 0, LocalDateTime.now()));

        KitchenTicket ticket = new KitchenTicket(ticketId, orderId, orderId,
                "Guest", 0, LocalDateTime.now());

        check("Kitchen ticket preserves numeric order links",
                ticket.getTicketId() == ticketId
                        && ticket.getOrderId() == order.getOrderId()
                        && ticket.getOrderNumber() == order.getOrderNumber()
                        && ticket.getTableNumber() == 0
                        && ticket.getAssignedBaristaId() == 0);

        int baristaId = ids.nextId(IdGenerator.Category.EMPLOYEE);
        ticket.assignBarista(baristaId);
        reject("Reject negative barista ID without overwriting assignment",
                () -> ticket.assignBarista(-1));
        check("Barista assignment remains unchanged",
                ticket.getAssignedBaristaId() == baristaId);

        System.out.println("------------------------------");
        System.out.println("ALL " + passed + " INTEGER ID MIGRATION TESTS PASSED");
    }

    private static void reject(String name, Runnable action) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            check(name, true);
            return;
        }
        throw new AssertionError("FAIL: " + name);
    }

    private static void check(String name, boolean condition) {
        if (!condition) {
            throw new AssertionError("FAIL: " + name);
        }
        passed++;
        System.out.println("PASS: " + name);
    }
}
