package pos_tests;

import kitchen.KitchenTicket;
import order.OrderStatus;

import java.time.LocalDateTime;
import java.time.Duration;

public class KitchenTicketTest {

    public static void main(String[] args) {

        KitchenTicket ticket = new KitchenTicket(
                "TICKET-001",
                "ORDER-ID-001",
                "ORDER-001",
                "Mohamed",
                "5",
                LocalDateTime.now()
        );

        // Test 1
        check("Initial ticket status",
                ticket.getStatus() == OrderStatus.PAID);

        // Test 2
        check("Initial preparation information",
                ticket.getAssignedBaristaId() == null
                        && ticket.getStartedAt() == null
                        && ticket.getReadyAt() == null
                        && ticket.getPreparationMinutes() == 0);

        // Test 3
        boolean exceptionCaught = false;

        try {
            ticket.startPreparation();
        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Reject preparation without barista",
                exceptionCaught
                        && ticket.getStatus() == OrderStatus.PAID);

        // Test 4
        exceptionCaught = false;

        try {
            ticket.markReady();
        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Reject skipping preparation",
                exceptionCaught
                        && ticket.getStatus() == OrderStatus.PAID);

        // Test 5
        exceptionCaught = false;

        try {
            ticket.assignBarista("");
        } catch (IllegalArgumentException e) {
            exceptionCaught = true;
        }

        check("Reject invalid barista ID",
                exceptionCaught
                        && ticket.getAssignedBaristaId() == null);

        // Test 6
        ticket.assignBarista("EMP-003");

        check("Assign barista",
                ticket.getAssignedBaristaId().equals("EMP-003")
                        && ticket.getStatus() == OrderStatus.PAID);

        // Test 7
        ticket.startPreparation();

        check("Start preparation",
                ticket.getStatus() == OrderStatus.PREPARING
                        && ticket.getStartedAt() != null
                        && !ticket.getStartedAt()
                        .isBefore(ticket.getQueuedAt()));

        // Test 8
        exceptionCaught = false;

        try {
            ticket.startPreparation();
        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Reject repeated preparation start",
                exceptionCaught
                        && ticket.getStatus() == OrderStatus.PREPARING);

        // Test 9
        exceptionCaught = false;

        try {
            ticket.assignBarista("EMP-004");
        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Reject reassignment during preparation",
                exceptionCaught
                        && ticket.getAssignedBaristaId().equals("EMP-003"));

        // Test 10
        exceptionCaught = false;

        try {
            ticket.markCompleted();
        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Reject completion before ready",
                exceptionCaught
                        && ticket.getStatus() == OrderStatus.PREPARING);

        // Test 11
        ticket.markReady();

        check("Mark ticket ready",
                ticket.getStatus() == OrderStatus.READY
                        && ticket.getReadyAt() != null
                        && !ticket.getReadyAt()
                        .isBefore(ticket.getStartedAt()));

        // Test 12
        long expectedMinutes = Duration.between(
                ticket.getStartedAt(),
                ticket.getReadyAt()
        ).toMinutes();

        long preparationMinutes =
                ticket.getPreparationMinutes();

        check("Preparation duration calculation",
                preparationMinutes == expectedMinutes
                        && preparationMinutes >= 0);

        // Test 13
        ticket.markCompleted();

        check("Complete ticket",
                ticket.getStatus() == OrderStatus.COMPLETED
                        && ticket.getPreparationMinutes()
                        == preparationMinutes);

        // Test 14
        exceptionCaught = false;

        try {
            ticket.startPreparation();
        } catch (IllegalStateException e) {
            exceptionCaught = true;
        }

        check("Reject restarting completed ticket",
                exceptionCaught
                        && ticket.getStatus() == OrderStatus.COMPLETED);

        System.out.println("------------------------------");
        System.out.println("ALL 14 KITCHEN TESTS PASSED");

        System.out.println();
        System.out.println("FINAL TICKET INFORMATION:");

        System.out.println("Ticket: " + ticket.getTicketId());
        System.out.println("Order: " + ticket.getOrderNumber());
        System.out.println("Barista: " + ticket.getAssignedBaristaId());
        System.out.println("Status: " + ticket.getStatus());
        System.out.println("Queued: " + ticket.getQueuedAt());
        System.out.println("Started: " + ticket.getStartedAt());
        System.out.println("Ready: " + ticket.getReadyAt());

        System.out.println("Preparation minutes: "
                + ticket.getPreparationMinutes());
    }

    private static void check(String testName,
                              boolean condition) {

        if (!condition) {
            throw new AssertionError("FAILED: " + testName);
        }

        System.out.println("PASS: " + testName);
    }
}