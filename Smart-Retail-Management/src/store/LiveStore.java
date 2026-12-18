package store;

import Shifts.AuditLog;
import Shifts.Shift;
import authentication_and_security.AuthenticationService;
import authentication_and_security.Employee;
import authentication_and_security.EmployeeManager;
import authentication_and_security.Owner;
import authentication_and_security.Password;
import authentication_and_security.Permission;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import discount.DiscountPolicy;
import discount.DiscountService;
import inventory.InventoryManager;
import inventory.StockBatch;
import inventory.StockItem;
import inventory.StockMovement;
import kitchen.KitchenService;
import kitchen.KitchenService.PreparationLine;
import kitchen.KitchenService.PreparationTicket;
import kitchen.KitchenTicket;
import order.MenuService;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.POSService;
import order.SelectedOption;
import payment.CardPayment;
import payment.CashPayment;
import payment.DigitalWalletPayment;
import payment.PaymentMethod;
import payment.PaymentResult;
import payment.PaymentStatus;
import persistence.AppState;
import persistence.StateCoordinator;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import receipt.Receipt;
import receipt.ReceiptService;
import transaction.Transaction;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static authentication_and_security.Permission.*;
import static java.math.BigDecimal.ZERO;

/**
 * The real store behind the console and the GUI. Each command runs inside one
 * {@link StateCoordinator#update} call: the POS, inventory and kitchen services
 * are rebuilt from the saved state, run once, and their records are written back.
 * The update saves to disk only if the whole state still validates, so a failed
 * step never leaves half a sale behind.
 */
public final class LiveStore {
    private static final String DEFAULT_STORE_NAME = "Smart Coffee";

    private final StateCoordinator state;
    private final Clock clock;

    public LiveStore(StateCoordinator state) {
        this(state, Clock.systemDefaultZone());
    }

    public LiveStore(StateCoordinator state, Clock clock) {
        this.state = Objects.requireNonNull(state);
        this.clock = Objects.requireNonNull(clock);
    }

    /** Staff, menu, stock and shop details for owners and managers. */
    public BackOffice backOffice() {
        return new BackOffice(state, clock);
    }

    // ================= STAFF =================

    public boolean isConfigured() {
        var shop = state.getCurrentState().getCoffeeShop();
        return shop != null && shop.getSettings() != null;
    }

    public boolean hasStaff() {
        return !state.getCurrentState().getEmployees().isEmpty();
    }

    /** Creates the first account. Only allowed while the store has no staff at all. */
    public void createOwner(String fullName, String phone, String email, String username, char[] password)
            throws IOException {
        try {
            char[] secret = password.clone();
            state.update(data -> {
                if (data.getCoffeeShop() == null || data.getCoffeeShop().getSettings() == null)
                    throw new IllegalStateException("Configure the store before creating staff accounts.");
                if (!data.getEmployees().isEmpty()) throw new BusinessException(BusinessCode.SETUP_COMPLETE);
                String id = Integer.toString(data.nextId(IdGenerator.Category.EMPLOYEE));
                Owner owner = new Owner(id, fullName, phone, email, username, ZERO, LocalDate.now(clock), secret);
                data.addEmployee(owner);
                data.log(owner, AuditLog.Action.ADD, id);
                return null;
            });
        } finally {
            Password.clear(password);
        }
    }

    /** Throws a BusinessException with a safe message when the credentials are wrong. */
    public StaffSession login(String username, char[] password) {
        AppState snapshot = state.getCurrentState();
        Employee employee = new AuthenticationService(new EmployeeManager(snapshot)).login(username, password);
        if (parseId(employee.getEmployeeId()) <= 0) throw new BusinessException(BusinessCode.INVALID_LOGIN);
        return new StaffSession(employee);
    }

    static Employee resolve(AppState data, StaffSession session, Permission... anyOf) {
        if (session == null) throw new SecurityException("Sign in first.");
        for (Employee employee : data.getEmployees()) {
            if (!employee.getEmployeeId().equals(session.getEmployeeId())) continue;
            if (!employee.isActive()) throw new SecurityException("This account is inactive. Sign in again.");
            if (anyOf.length == 0) return employee;
            for (Permission permission : anyOf) if (employee.hasPermission(permission)) return employee;
            throw new SecurityException("Your role cannot do that.");
        }
        throw new SecurityException("This account no longer exists. Sign in again.");
    }

    private static int parseId(String id) {
        try {
            return Integer.parseInt(id);
        } catch (NumberFormatException notNumeric) {
            return 0;
        }
    }

    private static int openShift(AppState data, Employee employee) {
        for (Shift shift : data.getShifts()) {
            if (!shift.isClosed() && shift.getEmployeeId().equals(employee.getEmployeeId()))
                return parseId(shift.getShiftId());
        }
        return 0;
    }

    // ================= MENU AND BASKET =================

    /** A read-only menu for a till: which products exist and whether stock allows them now. */
    public record Catalog(MenuService menu, String currency) {}

    public Catalog catalog(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        Till till = new Till(snapshot, resolve(snapshot, session, PROCESS_SALE));
        return new Catalog(till.menu, till.currency);
    }

    /** Prices the basket against the current menu without saving anything. */
    public Order preview(StaffSession session, Cart cart) {
        AppState snapshot = state.getCurrentState();
        Employee cashier = resolve(snapshot, session, PROCESS_SALE);
        Till till = new Till(snapshot, cashier);
        Order order = till.pos.createOrder(cashier, pickupName(cart), OrderType.TAKEAWAY);
        for (Cart.Line line : cart.lines()) till.pos.addOrderItem(order, till.item(line));
        if (!order.getItems().isEmpty() && !till.inventory.canFulfill(order))
            throw new IllegalStateException("Not enough stock for this basket. Lower a quantity.");
        return order;
    }

    private static String pickupName(Cart cart) {
        return cart.getPickupName().isBlank() ? "Guest" : cart.getPickupName();
    }

    /** Takes payment, deducts stock, queues drinks for the kitchen and saves the receipt. */
    public Receipt checkout(StaffSession session, Cart cart, PaymentMethod payment) throws IOException {
        if (cart.isEmpty()) throw new IllegalStateException("Add at least one item first.");
        Objects.requireNonNull(payment, "Choose a payment method.");
        return state.update(data -> {
            Employee cashier = resolve(data, session, PROCESS_SALE);
            Till till = new Till(data, cashier);
            Order order = till.pos.createOrder(cashier, pickupName(cart), OrderType.TAKEAWAY);
            for (Cart.Line line : cart.lines()) till.pos.addOrderItem(order, till.item(line));
            if (!till.pos.validateOrder(order))
                throw new IllegalStateException("Some items are sold out or changed. Review the basket.");
            Sale sale;
            try {
                sale = till.pos.checkout(cashier, order, payment);
            } catch (IllegalStateException declined) {
                if (order.getStatus() == OrderStatus.DRAFT)
                    throw new IllegalStateException("Payment was not approved. Nothing was charged or saved.");
                throw declined;
            }
            Receipt receipt = till.pos.generateReceipt(sale);

            data.addOrder(order);
            data.addTransaction(sale);
            data.addReceipt(receipt);
            Map<String, StockBatch> batches = new HashMap<>();
            for (StockBatch batch : data.getBatches()) batches.put(batch.getBatchId(), batch);
            for (StockMovement movement : till.inventory.getSaleMovements(sale.getTransactionId())) {
                batches.get(movement.getBatchId()).deduct(movement.getQuantityChange().negate());
                data.addStockMovement(movement);
            }
            if (order.requiresPreparation()) {
                for (KitchenTicket ticket : till.kitchen.getPendingTickets()) data.addKitchenTicket(ticket);
            } else {
                order.changeStatus(OrderStatus.COMPLETED);
            }
            return receipt;
        });
    }

    /** Issued receipts, newest first. */
    public List<Receipt> receipts(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        resolve(snapshot, session, PROCESS_SALE, PROCESS_REFUND);
        List<Receipt> receipts = new ArrayList<>(snapshot.getReceipts());
        receipts.sort(Comparator.comparing(Receipt::getIssuedAt).thenComparingInt(Receipt::getReceiptNumber).reversed());
        return List.copyOf(receipts);
    }

    /**
     * One till's services, built from a state for a single command. Stock items and
     * batches are loaded with a loader-only permission that closes before any sale.
     */
    private final class Till {
        final AppState data;
        final IdGenerator ids;
        final InventoryManager inventory;
        final MenuService menu;
        final KitchenService kitchen;
        final POSService pos;
        final String currency;
        final Map<String, Product> products = new HashMap<>();

        Till(AppState data, Employee actor) {
            this.data = data;
            var shop = data.getCoffeeShop();
            if (shop == null || shop.getSettings() == null)
                throw new IllegalStateException("Store settings are missing.");
            var settings = shop.getSettings();
            currency = settings.getCurrency();
            ids = new IdGenerator(data.getIdCounters());
            boolean[] loading = {true};
            inventory = new InventoryManager(clock, ids, (employee, permission) -> loading[0]);
            for (StockItem item : data.getStockItems()) inventory.addStockItem(actor, item);
            LocalDate today = LocalDate.now(clock);
            for (StockBatch batch : data.getBatches()) {
                if (batch.getReceivedDate().isAfter(today)) continue;
                try {
                    inventory.addBatch(actor, batch);
                } catch (IllegalArgumentException unusable) {
                    // A perishable lot without an expiry date cannot be sold safely.
                }
            }
            loading[0] = false;
            for (Product product : data.getProducts()) products.put(product.getProductId(), product);
            menu = new MenuService(data.getCategories(), data.getProducts(), new MenuService.StockCheck() {
                public boolean canSell(Product product) { return inventory.canSell(product); }
                public boolean canPrepare(MenuItem drink, DrinkVariant variant) {
                    return inventory.canPrepare(drink, variant);
                }
            });
            kitchen = new KitchenService(ids, (employee, permission) -> authorizedId(actor, employee, permission));
            DiscountService discounts = new DiscountService(new DiscountService.Rules() {
                public int authorizedId(Employee employee, Permission permission) {
                    return LiveStore.authorizedId(actor, employee, permission);
                }
                public boolean hasPermission(int employeeId, Permission permission) {
                    return data.getEmployees().stream().anyMatch(e -> parseId(e.getEmployeeId()) == employeeId
                            && e.hasPermission(permission));
                }
                public DiscountPolicy findPolicy(int policyId) {
                    return data.getDiscounts().stream().filter(p -> p.getPolicyId() == policyId)
                            .findFirst().orElse(null);
                }
                public BigDecimal cashierLimit(Order order) {
                    return order.calculateSubtotal().multiply(settings.getMaxCashierDiscount());
                }
            }, clock);
            String storeName = shop.getName() == null || shop.getName().isBlank() ? DEFAULT_STORE_NAME : shop.getName();
            String address = shop.getAddress() == null ? "" : shop.getAddress();
            POSService.Context context = new POSService.Context() {
                public POSService.Session requireCashier(Employee employee) {
                    if (employee != actor || !employee.hasPermission(PROCESS_SALE))
                        throw new SecurityException("Sign in as a cashier to sell.");
                    return new POSService.Session(parseId(employee.getEmployeeId()), openShift(data, employee),
                            employee.getFullName(), storeName, address, currency);
                }
                public int tableNumber(int sessionId) { return 0; }
                public int productNumber(String catalogId) {
                    int id = parseId(catalogId);
                    if (id <= 0) throw new IllegalArgumentException("Product " + catalogId + " needs a numeric ID.");
                    return id;
                }
                // Linking members to sales belongs to the loyalty module. The till sells to guests.
                public boolean activeCustomer(int customerId) { return false; }
            };
            pos = new POSService(context, ids, menu, inventory, discounts, kitchen, new ReceiptService(),
                    settings.getTaxRate().movePointRight(2));
        }

        OrderItem item(Cart.Line line) {
            Product product = products.get(line.productId());
            if (product == null || !menu.isProductAvailable(line.productId()))
                throw new IllegalArgumentException((product == null ? "That item" : product.getName())
                        + " is sold out or no longer on the menu.");
            OrderItem item = new OrderItem(ids.nextId(IdGenerator.Category.TRANSACTION_LINE), product,
                    BigDecimal.valueOf(line.quantity()), line.notes());
            if (product instanceof MenuItem drink) {
                DrinkVariant size = line.variantId() == null ? drink.getAvailableVariants().getFirst()
                        : drink.findVariant(line.variantId());
                if (size == null) throw new IllegalArgumentException("Choose an available size.");
                item.selectVariant(size);
                for (var choice : line.options().entrySet()) {
                    item.addOption(new SelectedOption(findOption(drink, choice.getKey()), choice.getValue()));
                }
            } else if (!line.options().isEmpty() || line.variantId() != null) {
                throw new IllegalArgumentException(product.getName() + " has no sizes or extras.");
            }
            return item;
        }
    }

    private static DrinkOption findOption(MenuItem drink, String optionId) {
        for (OptionGroup group : drink.getOptionGroups()) {
            for (DrinkOption option : group.getOptions()) {
                if (option.getOptionId().equals(optionId)) return option;
            }
        }
        throw new IllegalArgumentException("That extra is no longer offered.");
    }

    private static int authorizedId(Employee actor, Employee employee, Permission permission) {
        return employee != null && employee == actor && employee.hasPermission(permission)
                ? parseId(employee.getEmployeeId()) : 0;
    }

    // ================= KITCHEN =================

    /** Open tickets, oldest first, for baristas and for cashiers handing over ready orders. */
    public List<PreparationTicket> kitchenBoard(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        resolve(snapshot, session, PREPARE_ORDER, PROCESS_SALE);
        Map<Integer, Order> orders = new HashMap<>();
        for (Order order : snapshot.getOrders()) orders.put(order.getOrderId(), order);
        List<PreparationTicket> board = new ArrayList<>();
        for (KitchenTicket ticket : snapshot.getKitchenTickets()) {
            if (ticket.getStatus() == OrderStatus.COMPLETED) continue;
            Order order = orders.get(ticket.getOrderId());
            List<PreparationLine> lines = new ArrayList<>();
            for (OrderItem line : order.getItems()) {
                var size = line.getSelectedVariant();
                lines.add(new PreparationLine(line.getQuantity(), line.getProduct().getName(),
                        size == null ? "" : size.getSizeName(),
                        line.getOptions().stream().map(o -> o.getQuantity() + " × " + o.getOption().getName()).toList(),
                        line.getSpecialInstructions()));
            }
            board.add(new PreparationTicket(ticket.getTicketId(), ticket.getOrderNumber(), ticket.getPickupName(),
                    ticket.getTableNumber(), ticket.getStatus(), ticket.getQueuedAt(), order.getCustomerNotes(), lines));
        }
        board.sort(Comparator.comparing(PreparationTicket::queuedAt).thenComparingInt(PreparationTicket::ticketId));
        return List.copyOf(board);
    }

    /**
     * Moves a ticket one stage: waiting to preparing, preparing to ready, ready to
     * handed over. {@code shown} is the stage the screen displayed; a stale screen is refused.
     */
    public OrderStatus advanceTicket(StaffSession session, int ticketId, OrderStatus shown) throws IOException {
        return state.update(data -> {
            Employee actor = resolve(data, session);
            int actorId = parseId(actor.getEmployeeId());
            KitchenTicket ticket = data.getKitchenTickets().stream().filter(t -> t.getTicketId() == ticketId)
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Unknown ticket " + ticketId + "."));
            Order order = data.getOrders().stream().filter(o -> o.getOrderId() == ticket.getOrderId())
                    .findFirst().orElseThrow(() -> new IllegalStateException("The ticket's order is missing."));
            if (shown != null && shown != ticket.getStatus())
                throw new IllegalStateException("This ticket has already changed.");
            if (order.getStatus() != ticket.getStatus())
                throw new IllegalStateException("Order and ticket are out of sync.");
            switch (ticket.getStatus()) {
                case PAID -> {
                    resolve(data, session, PREPARE_ORDER);
                    ticket.assignBarista(actorId);
                    ticket.startPreparation();
                    order.changeStatus(OrderStatus.PREPARING);
                }
                case PREPARING -> {
                    resolve(data, session, PREPARE_ORDER);
                    if (ticket.getAssignedBaristaId() != actorId)
                        throw new SecurityException("Only the barista who started this order can mark it ready.");
                    ticket.markReady();
                    order.changeStatus(OrderStatus.READY);
                }
                case READY -> {
                    resolve(data, session, PROCESS_SALE, PREPARE_ORDER);
                    ticket.markCompleted();
                    order.changeStatus(OrderStatus.COMPLETED);
                }
                default -> throw new IllegalStateException("This ticket is already closed.");
            }
            return ticket.getStatus();
        });
    }

    // ================= REFUNDS =================

    public record RefundLine(int saleLineId, String description, BigDecimal sold, BigDecimal returned) {
        public BigDecimal remaining() { return sold.subtract(returned); }
    }

    public record RefundableSale(Receipt receipt, OrderStatus status, String paymentMethod,
                                 List<RefundLine> lines, BigDecimal refunded) {
        public RefundableSale { lines = List.copyOf(lines); }
    }

    public record RefundQuote(int receiptNumber, int saleId, int previousReturns,
                              Map<Integer, BigDecimal> quantities, String reason,
                              BigDecimal amount, String paymentMethod) {
        public RefundQuote { quantities = Map.copyOf(quantities); }
    }

    private record RefundPlan(RefundQuote quote, Sale sale, List<ReturnItem> items) {}

    public RefundableSale findSale(StaffSession session, int receiptNumber) {
        AppState snapshot = state.getCurrentState();
        resolve(snapshot, session, PROCESS_REFUND);
        Receipt receipt = receipt(snapshot, receiptNumber);
        Sale sale = sale(snapshot, receipt);
        Map<Integer, BigDecimal> returned = new HashMap<>();
        BigDecimal refunded = ZERO;
        for (Return refund : returns(snapshot, sale)) {
            refunded = refunded.add(refund.getTotal());
            for (ReturnItem item : refund.getItems())
                returned.merge(item.getOriginalSaleLineId(), item.getReturnedQuantity(), BigDecimal::add);
        }
        List<RefundLine> lines = new ArrayList<>();
        for (SaleItem item : sale.getItems()) {
            String label = item.getProductName();
            if (!item.getVariantDescription().isBlank()) label += " · " + item.getVariantDescription();
            if (!item.getSelectedOptions().isBlank()) label += " + " + item.getSelectedOptions();
            lines.add(new RefundLine(item.getSaleLineId(), label, item.getQuantity(),
                    returned.getOrDefault(item.getSaleLineId(), ZERO)));
        }
        return new RefundableSale(receipt, order(snapshot, sale).getStatus(),
                sale.getPayment().getPaymentMethod(), lines, refunded);
    }

    public RefundQuote quoteRefund(StaffSession session, int receiptNumber, Map<Integer, BigDecimal> quantities,
                                   String reason) {
        AppState snapshot = state.getCurrentState();
        resolve(snapshot, session, PROCESS_REFUND);
        return planRefund(snapshot, receiptNumber, quantities, reason).quote();
    }

    /**
     * Records a refund approved by a manager or owner (a different person, unless the owner
     * is refunding), who confirms with their
     * own password at the till. {@code externallyApproved} is the card or wallet terminal's
     * answer; cash refunds ignore it.
     */
    public Return refund(StaffSession session, RefundQuote quote, String approverUsername, char[] approverPassword,
                         boolean externallyApproved) throws IOException {
        try {
            char[] secret = approverPassword.clone();
            return state.update(data -> {
                Employee actor = resolve(data, session, PROCESS_REFUND);
                Employee approver = new AuthenticationService(new EmployeeManager(data))
                        .login(approverUsername, secret);
                if (!approver.hasPermission(APPROVE_REFUND))
                    throw new SecurityException("A manager or owner must approve refunds.");
                // An owner answers only to themselves, so an owner may confirm their own refund
                // with their password. Everyone else needs a second person.
                if (approver.getEmployeeId().equals(actor.getEmployeeId()) && !(approver instanceof Owner))
                    throw new SecurityException("A different manager or the owner must approve your refund.");
                RefundPlan plan = planRefund(data, quote.receiptNumber(), quote.quantities(), quote.reason());
                if (!plan.quote().equals(quote))
                    throw new IllegalStateException("This sale changed since the review. Review the refund again.");
                Sale sale = plan.sale();
                PaymentResult original = sale.getPayment();
                PaymentMethod method = switch (original.getPaymentMethod()) {
                    case "CASH" -> new CashPayment(ZERO);
                    case "CARD" -> new CardPayment(original.getReference(), externallyApproved);
                    case "DIGITAL_WALLET" -> new DigitalWalletPayment("Wallet", original.getReference(),
                            externallyApproved);
                    default -> throw new IllegalStateException("Unsupported payment method.");
                };
                PaymentResult result = method.refund(quote.amount(), original.getReference());
                if (result.getStatus() != PaymentStatus.REFUNDED)
                    throw new IllegalStateException("The refund was declined. Nothing was recorded.");
                Return refund = new Return(data.nextId(IdGenerator.Category.TRANSACTION),
                        parseId(actor.getEmployeeId()), LocalDateTime.now(clock), sale.getTransactionId(),
                        parseId(approver.getEmployeeId()), quote.reason(), openShift(data, actor),
                        plan.items(), result);
                data.addTransaction(refund);
                return refund;
            });
        } finally {
            Password.clear(approverPassword);
        }
    }

    private RefundPlan planRefund(AppState data, int receiptNumber, Map<Integer, BigDecimal> quantities,
                                  String reason) {
        Receipt receipt = receipt(data, receiptNumber);
        Sale sale = sale(data, receipt);
        if (order(data, sale).getStatus() != OrderStatus.COMPLETED)
            throw new IllegalStateException("Hand the order over before refunding it.");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Enter a refund reason.");
        if (quantities == null || quantities.isEmpty())
            throw new IllegalArgumentException("Choose at least one item to refund.");
        List<Return> history = returns(data, sale);
        List<ReturnItem> previous = new ArrayList<>();
        BigDecimal refunded = ZERO;
        for (Return refund : history) {
            previous.addAll(refund.getItems());
            refunded = refunded.add(refund.getTotal());
        }
        ReturnService calculator = new ReturnService();
        List<ReturnItem> items = new ArrayList<>();
        for (SaleItem line : sale.getItems()) {
            BigDecimal quantity = quantities.get(line.getSaleLineId());
            if (quantity != null) items.add(calculator.calculateReturnItem(line, previous, quantity, false));
        }
        if (items.size() != quantities.size())
            throw new IllegalArgumentException("That line is not on receipt " + receiptNumber + ".");
        BigDecimal amount = items.stream().map(ReturnItem::getRefundAmount).reduce(ZERO, BigDecimal::add);
        if (amount.signum() <= 0) throw new IllegalArgumentException("Nothing left to refund on those lines.");
        if (refunded.add(amount).compareTo(sale.getTotal()) > 0)
            throw new IllegalStateException("The refund would exceed what the customer paid.");
        RefundQuote quote = new RefundQuote(receiptNumber, sale.getTransactionId(), history.size(),
                quantities, reason.strip(), amount, sale.getPayment().getPaymentMethod());
        return new RefundPlan(quote, sale, List.copyOf(items));
    }

    private static Receipt receipt(AppState data, int receiptNumber) {
        return data.getReceipts().stream().filter(r -> r.getReceiptNumber() == receiptNumber).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No receipt " + receiptNumber + "."));
    }

    private static Sale sale(AppState data, Receipt receipt) {
        for (Transaction transaction : data.getTransactions()) {
            if (transaction instanceof Sale sale && sale.getTransactionId() == receipt.getSaleId()) return sale;
        }
        throw new IllegalStateException("The sale for this receipt is missing.");
    }

    private static Order order(AppState data, Sale sale) {
        return data.getOrders().stream().filter(o -> o.getOrderId() == sale.getOrderId()).findFirst()
                .orElseThrow(() -> new IllegalStateException("The order for this sale is missing."));
    }

    private static List<Return> returns(AppState data, Sale sale) {
        List<Return> result = new ArrayList<>();
        for (Transaction transaction : data.getTransactions()) {
            if (transaction instanceof Return refund && refund.getOriginalSaleId() == sale.getTransactionId())
                result.add(refund);
        }
        result.sort(Comparator.comparing(Return::getTimestamp).thenComparingInt(Return::getTransactionId));
        return result;
    }
}
