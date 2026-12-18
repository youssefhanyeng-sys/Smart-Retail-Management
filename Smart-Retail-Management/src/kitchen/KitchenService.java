package kitchen;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** One queue per in-memory state. Only this service should advance queued orders. */
public final class KitchenService {
    @FunctionalInterface
    public interface StaffAccess {
        // Resolve the current active employee and permission. Return zero for denial.
        int authorizedId(Employee actor, Permission permission);
    }

    private final IdGenerator ids;
    private final StaffAccess staff;
    private final Map<Integer, KitchenTicket> tickets = new LinkedHashMap<>();
    private final Map<Integer, Order> orders = new LinkedHashMap<>();
    private final Map<Integer, Integer> ticketByOrder = new LinkedHashMap<>();

    public KitchenService(IdGenerator ids, StaffAccess staff) {
        this.ids = Objects.requireNonNull(ids);
        this.staff = Objects.requireNonNull(staff);
    }

    // Use the actual table number, never the table session ID. Takeaway uses zero.
    public synchronized KitchenTicket enqueueOrder(Order order, int tableNumber) {
        Objects.requireNonNull(order);
        int orderId = order.getOrderId();
        Integer existing = ticketByOrder.get(orderId);
        if (existing != null) {
            KitchenTicket ticket = tickets.get(existing);
            if (orders.get(orderId) != order || ticket.getTableNumber() != tableNumber) {
                throw new IllegalArgumentException("Conflicting order or table");
            }
            checkStatus(ticket);
            return new KitchenTicket(ticket);
        }
        if (order.getStatus() != OrderStatus.PAID || !order.requiresPreparation()) {
            throw new IllegalStateException("Only paid orders requiring preparation can queue");
        }
        if (order.getType() == OrderType.DINE_IN ? tableNumber <= 0 : tableNumber != 0) {
            throw new IllegalArgumentException("Table number does not match order type");
        }

        int ticketId = ids.nextId(IdGenerator.Category.KITCHEN_TICKET);
        KitchenTicket ticket = new KitchenTicket(ticketId, orderId, order.getOrderNumber(),
                order.getPickupName(), tableNumber, LocalDateTime.now());
        tickets.put(ticketId, ticket);
        orders.put(orderId, order);
        ticketByOrder.put(orderId, ticketId);
        return new KitchenTicket(ticket);
    }

    public synchronized List<KitchenTicket> getPendingTickets() {
        return tickets.values().stream()
                .filter(ticket -> ticket.getStatus() != OrderStatus.COMPLETED)
                .map(KitchenTicket::new).toList();
    }

    // The board never receives a mutable order, customer account or payment details.
    public record PreparationLine(BigDecimal quantity, String product, String size,
                                  List<String> options, String instructions) {
        public PreparationLine { options = List.copyOf(options); }

        private static PreparationLine from(OrderItem line) {
            var variant = line.getSelectedVariant();
            var options = line.getOptions().stream()
                    .map(option -> option.getQuantity() + " × " + option.getOption().getName()).toList();
            return new PreparationLine(line.getQuantity(), line.getProduct().getName(),
                    variant == null ? "" : variant.getSizeName(), options, line.getSpecialInstructions());
        }
    }

    public record PreparationTicket(int ticketId, int orderNumber, String pickupName, int tableNumber,
                                    OrderStatus status, LocalDateTime queuedAt, String notes,
                                    List<PreparationLine> lines) {
        public PreparationTicket { lines = List.copyOf(lines); }
    }

    public synchronized List<PreparationTicket> getPreparationBoard(Employee actor) {
        requireBarista(actor);
        return tickets.values().stream()
                .filter(ticket -> ticket.getStatus() != OrderStatus.COMPLETED)
                .map(ticket -> {
                    checkStatus(ticket);
                    Order order = orders.get(ticket.getOrderId());
                    return new PreparationTicket(ticket.getTicketId(), ticket.getOrderNumber(),
                            ticket.getPickupName(), ticket.getTableNumber(), ticket.getStatus(),
                            ticket.getQueuedAt(), order.getCustomerNotes(),
                            order.getItems().stream().map(PreparationLine::from).toList());
                }).toList();
    }

    public synchronized List<KitchenTicket> getPreparationHistory() {
        return tickets.values().stream()
                .filter(ticket -> ticket.getStatus() == OrderStatus.COMPLETED)
                .map(KitchenTicket::new).toList();
    }

    private int requireBarista(Employee actor) {
        if (actor == null) throw new SecurityException("Employee required");
        int id = staff.authorizedId(actor, Permission.PREPARE_ORDER);
        if (id <= 0) throw new SecurityException("Preparation permission required");
        return id;
    }

    private void checkStatus(KitchenTicket ticket) {
        if (orders.get(ticket.getOrderId()).getStatus() != ticket.getStatus()) {
            throw new IllegalStateException("Order and ticket are out of sync");
        }
    }

    private KitchenTicket find(int ticketId) {
        KitchenTicket ticket = tickets.get(ticketId);
        if (ticket == null) throw new IllegalArgumentException("Unknown ticket");
        checkStatus(ticket);
        return ticket;
    }

    public synchronized void assignTicket(Employee barista, int ticketId) {
        int id = requireBarista(barista);
        find(ticketId).assignBarista(id);
    }

    private KitchenTicket assignedCopy(Employee barista, int ticketId) {
        int id = requireBarista(barista);
        KitchenTicket ticket = find(ticketId);
        if (ticket.getAssignedBaristaId() != id) {
            throw new SecurityException("Only the assigned barista can prepare this order");
        }
        return new KitchenTicket(ticket);
    }

    // Validate changes on a copy. Publish only after the order accepts the transition.
    private void publish(KitchenTicket next) {
        orders.get(next.getOrderId()).changeStatus(next.getStatus());
        tickets.put(next.getTicketId(), next);
    }

    public synchronized void startOrder(Employee barista, int ticketId) {
        KitchenTicket next = assignedCopy(barista, ticketId);
        next.startPreparation();
        publish(next);
    }

    public synchronized void markOrderReady(Employee barista, int ticketId) {
        KitchenTicket next = assignedCopy(barista, ticketId);
        next.markReady();
        publish(next);
    }

    // Delivery may be recorded by a cashier or a barista with current permission.
    public synchronized void completeOrder(Employee actor, int orderId) {
        if (actor == null || (staff.authorizedId(actor, Permission.PROCESS_SALE) <= 0
                && staff.authorizedId(actor, Permission.PREPARE_ORDER) <= 0)) {
            throw new SecurityException("Delivery permission required");
        }
        Integer ticketId = ticketByOrder.get(orderId);
        if (ticketId == null) throw new IllegalArgumentException("Order has no ticket");
        KitchenTicket next = new KitchenTicket(find(ticketId));
        next.markCompleted();
        publish(next);
    }
}
