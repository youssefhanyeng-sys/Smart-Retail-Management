package pos_tests;

import authentication_and_security.Barista;
import authentication_and_security.Cashier;
import authentication_and_security.Employee;
import authentication_and_security.Permission;
import kitchen.KitchenService;
import kitchen.KitchenTicket;
import order.*;
import product.*;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public class KitchenServiceTest {
    private static int passed;
    private static final Employee barista = new Barista("3", "barista", "010", "barista@example.test", "barista",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee other = new Barista("4", "other", "010", "other@example.test", "other",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee cashier = new Cashier("2", "cashier", "010", "cashier@example.test", "cashier",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee guest = new Barista("5", "guest", "010", "guest@example.test", "guest",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static boolean active = true;

    private static int authorize(Employee actor, Permission permission) {
        if (actor == cashier && permission == Permission.PROCESS_SALE) return 7;
        if (permission != Permission.PREPARE_ORDER) return 0;
        if (actor == barista && active) return 12;
        if (actor == other) return 13;
        return 0;
    }

    private static Order drink(int id, OrderType type) {
        Order order = new Order(id, id + 100, "Ahmed", 7, type, BigDecimal.ZERO);
        if (type == OrderType.DINE_IN) order.setTableSessionId(800);
        Recipe recipe = new Recipe("R", "Coffee");
        recipe.addIngredient(new RecipeItem("beans", BigDecimal.TEN));
        DrinkVariant small = new DrinkVariant("S", "Small", BigDecimal.TEN, recipe);
        MenuItem coffee = new MenuItem("C", "COF", "Coffee", "", "D", BigDecimal.TEN, null, 2);
        coffee.addVariant(small);
        OrderItem line = new OrderItem(1, coffee, BigDecimal.ONE, "");
        line.selectVariant(small);
        order.addItem(line);
        return order;
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        passed++;
        System.out.println("PASS: " + label);
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable action, String label) {
        try {
            action.run();
        } catch (RuntimeException ex) {
            if (!type.isInstance(ex)) throw ex;
            check(true, label);
            return;
        }
        throw new AssertionError(label);
    }

    public static void main(String[] args) {
        active = true;
        passed = 0;
        KitchenService service = new KitchenService(new IdGenerator(), KitchenServiceTest::authorize);
        Order first = drink(41, OrderType.TAKEAWAY);
        first.setCustomerNotes("Use a lid");
        reject(IllegalStateException.class, () -> service.enqueueOrder(first, 0), "Reject draft");
        Order retail = new Order(99, 199, "Guest", 7, OrderType.TAKEAWAY, BigDecimal.ZERO);
        retail.addItem(new OrderItem(1, new UnitProduct("M", "MUG", "Mug", "", "G",
                BigDecimal.TEN, null, "cups"), BigDecimal.ONE, ""));
        retail.changeStatus(OrderStatus.PAID);
        reject(IllegalStateException.class, () -> service.enqueueOrder(retail, 0), "Reject retail only");
        first.changeStatus(OrderStatus.PAID);
        reject(IllegalArgumentException.class, () -> service.enqueueOrder(first, 3), "Reject takeaway table");
        KitchenTicket snapshot = service.enqueueOrder(first, 0);
        int id = snapshot.getTicketId();
        check(id == 1 && snapshot.getOrderId() == 41, "Shared ticket generator and order link");
        check(service.enqueueOrder(first, 0).getTicketId() == id
                && service.getPendingTickets().size() == 1, "Retry preserves ticket");
        reject(IllegalArgumentException.class, () -> service.enqueueOrder(drink(41, OrderType.TAKEAWAY), 0),
                "Reject different order with same ID");
        Order second = drink(42, OrderType.DINE_IN);
        second.changeStatus(OrderStatus.PAID);
        reject(IllegalArgumentException.class, () -> service.enqueueOrder(second, 0), "Dine-in needs table");
        int secondId = service.enqueueOrder(second, 5).getTicketId();
        List<KitchenTicket> queue = service.getPendingTickets();
        reject(SecurityException.class, () -> service.getPreparationBoard(guest), "Reject guest board");
        reject(SecurityException.class, () -> service.getPreparationBoard(cashier), "Require kitchen access");
        var board = service.getPreparationBoard(barista);
        check(board.size() == 2 && board.getFirst().getOrderNumber() == 141
                && board.getLast().getTableNumber() == 5, "Board order and table numbers");
        var line = board.getFirst().getLines().getFirst();
        check(line.getProduct().equals("Coffee") && line.getSize().equals("Small")
                && board.getFirst().getNotes().equals("Use a lid"), "Preparation details");
        reject(UnsupportedOperationException.class, board::clear, "Protect kitchen board");
        reject(UnsupportedOperationException.class, board.getFirst().getLines()::clear, "Protect preparation lines");
        check(queue.get(0).getTicketId() == id && queue.get(1).getTicketId() == secondId, "Queue order");
        check(queue.get(1).getTableNumber() == 5, "Table number differs from session ID");
        reject(UnsupportedOperationException.class, queue::clear, "Protect pending list");
        snapshot.assignBarista(99);
        queue.get(0).assignBarista(98);
        check(service.getPendingTickets().get(0).getAssignedBaristaId() == 0, "Isolate returned tickets");
        reject(SecurityException.class, () -> service.assignTicket(guest, id), "Reject unauthorized assignment");
        reject(SecurityException.class, () -> service.startOrder(barista, id), "Require assignment");
        reject(IllegalArgumentException.class, () -> service.assignTicket(barista, 777), "Reject unknown ticket");
        service.assignTicket(barista, id);
        reject(SecurityException.class, () -> service.startOrder(other, id), "Reject wrong barista");
        active = false;
        reject(SecurityException.class, () -> service.getPreparationBoard(barista), "Recheck read access");
        reject(SecurityException.class, () -> service.startOrder(barista, id), "Recheck active permission");
        active = true;
        reject(IllegalStateException.class, () -> service.markOrderReady(barista, id), "Reject skipping preparation");
        check(first.getStatus() == OrderStatus.PAID && service.getPendingTickets().get(0).getStartedAt() == null,
                "Rejected transitions preserve both records");
        service.startOrder(barista, id);
        check(board.getFirst().getStatus() == OrderStatus.PAID
                && service.getPreparationBoard(barista).getFirst().getStatus() == OrderStatus.PREPARING,
                "Board snapshots are independent");
        KitchenTicket started = service.getPendingTickets().get(0);
        check(started.getStatus() == OrderStatus.PREPARING && first.getStatus() == started.getStatus(),
                "Preparation synchronized");
        reject(IllegalStateException.class, () -> service.assignTicket(other, id), "Reject reassignment in progress");
        reject(IllegalStateException.class, () -> service.completeOrder(cashier, 41), "Reject early delivery");
        reject(SecurityException.class, () -> service.markOrderReady(other, id), "Require assigned barista for ready");
        service.markOrderReady(barista, id);
        KitchenTicket ready = service.getPendingTickets().get(0);
        check(first.getStatus() == OrderStatus.READY && ready.getStatus() == first.getStatus(), "Ready synchronized");
        check(ready.getStartedAt().equals(started.getStartedAt()) && ready.getReadyAt() != null,
                "Preserve preparation timestamps");
        reject(SecurityException.class, () -> service.completeOrder(guest, 41), "Reject unauthorized delivery");
        reject(IllegalArgumentException.class, () -> service.completeOrder(cashier, id), "Delivery uses order ID");
        service.completeOrder(cashier, 41);
        check(first.getStatus() == OrderStatus.COMPLETED && first.getCompletedAt() != null, "Record delivery time");
        check(service.getPendingTickets().size() == 1 && service.getPendingTickets().get(0).getOrderId() == 42,
                "Only second order remains");
        List<KitchenTicket> history = service.getPreparationHistory();
        check(history.size() == 1 && history.get(0).getStatus() == OrderStatus.COMPLETED, "Completed history");
        reject(UnsupportedOperationException.class, history::clear, "Protect history");
        reject(IllegalStateException.class, () -> service.completeOrder(cashier, 41), "Reject repeated delivery");
        check(service.enqueueOrder(first, 0).getStatus() == OrderStatus.COMPLETED
                && service.getPendingTickets().size() == 1, "Retry never reopens completed order");
        second.changeStatus(OrderStatus.PREPARING);
        reject(IllegalStateException.class, () -> service.assignTicket(barista, secondId), "Detect external change");
        System.out.println("ALL " + passed + " KITCHEN SERVICE TESTS PASSED");
    }
}
