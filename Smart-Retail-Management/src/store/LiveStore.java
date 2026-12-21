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
import customer_loyalty.Customer;
import customer_loyalty.LoyaltyAccount;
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
import transaction.returns.ReturnRequest;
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

    /** Reports, expenses and cash shifts. */
    public Accounts accounts() {
        return new Accounts(state, clock);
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

    static int parseId(String id) {
        try {
            return Integer.parseInt(id);
        } catch (NumberFormatException notNumeric) {
            return 0;
        }
    }

    // ================= MENU AND BASKET =================

    /** A read-only menu for a till: which products exist and whether stock allows them now. */
    /**
     * {@code pointValue} is what one loyalty point is worth at the till, or null when the shop
     * has no active points reward.
     */
    public record Catalog(MenuService menu, String currency, List<DiscountView> discounts, BigDecimal pointValue) {
        public Catalog { discounts = List.copyOf(discounts); }
    }

    /** A discount a cashier can pick; {@code needsApproval} means a manager must confirm it. */
    public record DiscountView(int policyId, String name, String description, boolean needsApproval) {
        @Override public String toString() { return name + " (" + description + ")"; }
    }

    public Catalog catalog(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        Workspace work = new Workspace(snapshot, resolve(snapshot, session, PROCESS_SALE), clock);
        List<DiscountView> discounts = new ArrayList<>();
        LocalDate today = LocalDate.now(clock);
        for (DiscountPolicy policy : work.activePolicies()) {
            if (policy.getType() == discount.DiscountType.LOYALTY_REWARD) continue;
            if (policy.getValidFrom() != null && policy.getValidFrom().isAfter(today)) continue;
            if (policy.getValidTo() != null && policy.getValidTo().isBefore(today)) continue;
            String amount = policy.getType() == discount.DiscountType.PERCENTAGE
                    ? policy.getDiscountValue().stripTrailingZeros().toPlainString() + "% off"
                    : policy.getDiscountValue().toPlainString() + " " + work.currency + " off";
            if (policy.getMinimumOrder().signum() > 0)
                amount += ", from " + policy.getMinimumOrder().toPlainString();
            discounts.add(new DiscountView(policy.getPolicyId(), policy.getName(), amount,
                    policy.isRequiresApproval()));
        }
        DiscountPolicy reward = work.pointsReward();
        return new Catalog(work.menu, work.currency, discounts, reward == null ? null : reward.getDiscountValue());
    }

    /** Prices the basket against the current menu without saving anything. */
    public Order preview(StaffSession session, Cart cart) {
        AppState snapshot = state.getCurrentState();
        Workspace work = new Workspace(snapshot, resolve(snapshot, session, PROCESS_SALE), clock);
        Order order = buildOrder(work, cart, null);
        if (!order.getItems().isEmpty() && !work.inventory.canFulfill(order))
            throw new IllegalStateException("Not enough stock for this basket. Lower a quantity.");
        return order;
    }

    private static String pickupName(Cart cart) {
        return cart.getPickupName().isBlank() ? "Guest" : cart.getPickupName();
    }

    /**
     * Builds the draft order for a basket: lines, dine-in table, registered customer and
     * discount. A discount that needs approval is applied only when {@code approver} is a
     * verified manager or owner; a preview without one shows the price before discount.
     */
    private Order buildOrder(Workspace work, Cart cart, Employee approver) {
        String pickup = pickupName(cart);
        if (cart.getPickupName().isBlank() && cart.getCustomerId() > 0)
            pickup = work.customer(cart.getCustomerId()).getFullName();
        Order order = work.pos.createOrder(work.actor, pickup, cart.getOrderType());
        if (cart.getOrderType() == OrderType.DINE_IN) {
            if (cart.getTableNumber() <= 0) throw new IllegalArgumentException("Enter the table number.");
            order.setTableSessionId(cart.getTableNumber());
        }
        if (cart.getCustomerId() > 0) work.pos.attachCustomer(order, work.customer(cart.getCustomerId()));
        Map<String, Product> products = new HashMap<>();
        for (Product product : work.data.getProducts()) products.put(product.getProductId(), product);
        for (Cart.Line line : cart.lines()) work.pos.addOrderItem(order, item(work, products, line));
        if (cart.getPointsToRedeem() > 0 && !order.getItems().isEmpty()) {
            if (cart.getDiscountPolicyId() > 0)
                throw new IllegalArgumentException("Use either a discount or loyalty points, not both.");
            DiscountPolicy reward = work.pointsReward();
            if (reward == null) throw new IllegalStateException("This shop does not offer points rewards.");
            LoyaltyAccount account = cart.getCustomerId() <= 0 ? null : work.loyalty.findAccount(cart.getCustomerId());
            if (account == null) throw new IllegalArgumentException("Choose a loyalty member to use points.");
            work.discounts.redeemPoints(work.actor, order, reward.getPolicyId(), cart.getPointsToRedeem(),
                    account.getPointsBalance());
        }
        if (cart.getDiscountPolicyId() > 0 && !order.getItems().isEmpty()) {
            var result = work.discounts.applyDiscount(work.actor, order, cart.getDiscountPolicyId());
            if (result == DiscountService.Result.APPROVAL_REQUIRED && approver != null) {
                work.setApprover(approver);
                work.discounts.approveDiscount(approver, order);
            }
        }
        return order;
    }

    /** Whether the basket's discount needs a manager's password at payment. */
    public boolean discountNeedsApproval(StaffSession session, Cart cart) {
        if (cart.getDiscountPolicyId() <= 0 || cart.isEmpty()) return false;
        AppState snapshot = state.getCurrentState();
        Workspace work = new Workspace(snapshot, resolve(snapshot, session, PROCESS_SALE), clock);
        Order order = work.pos.createOrder(work.actor, pickupName(cart), cart.getOrderType());
        if (cart.getOrderType() == OrderType.DINE_IN && cart.getTableNumber() > 0)
            order.setTableSessionId(cart.getTableNumber());
        Map<String, Product> products = new HashMap<>();
        for (Product product : work.data.getProducts()) products.put(product.getProductId(), product);
        for (Cart.Line line : cart.lines()) work.pos.addOrderItem(order, item(work, products, line));
        return work.discounts.applyDiscount(work.actor, order, cart.getDiscountPolicyId())
                == DiscountService.Result.APPROVAL_REQUIRED;
    }

    /** Takes payment, deducts stock, queues drinks for the kitchen and saves the receipt. */
    public Receipt checkout(StaffSession session, Cart cart, PaymentMethod payment) throws IOException {
        return checkout(session, cart, payment, null, null);
    }

    /**
     * Checkout with a manager's or owner's sign-in for a discount that needs approval.
     * The approver must be a different person from the cashier.
     */
    public Receipt checkout(StaffSession session, Cart cart, PaymentMethod payment,
                            String approverUsername, char[] approverPassword) throws IOException {
        if (cart.isEmpty()) throw new IllegalStateException("Add at least one item first.");
        Objects.requireNonNull(payment, "Choose a payment method.");
        char[] secret = approverPassword == null ? null : approverPassword.clone();
        try {
            return state.update(data -> {
                Employee cashier = resolve(data, session, PROCESS_SALE);
                Workspace work = new Workspace(data, cashier, clock);
                Employee approver = secret == null ? null : verify(data, approverUsername, secret, APPROVE_DISCOUNT);
                Order order = buildOrder(work, cart, approver);
                if (cart.getDiscountPolicyId() > 0 && order.getDiscountPolicyId() == 0)
                    throw new SecurityException("This discount needs a manager or owner to approve it.");
                if (!work.pos.validateOrder(order))
                    throw new IllegalStateException("Some items are sold out or changed. Review the basket.");
                Sale sale;
                try {
                    sale = work.pos.checkout(cashier, order, payment);
                } catch (IllegalStateException declined) {
                    if (order.getStatus() == OrderStatus.DRAFT)
                        throw new IllegalStateException("Payment was not approved. Nothing was charged or saved.");
                    throw declined;
                }
                Receipt receipt = work.pos.generateReceipt(sale);
                if (!order.requiresPreparation()) order.changeStatus(OrderStatus.COMPLETED);
                data.addOrder(order);
                data.addTransaction(sale);
                data.addReceipt(receipt);
                work.writeBack();
                work.loyalty.spendPoints(sale, order.getRedeemedPoints());
                work.loyalty.awardPoints(sale);
                return receipt;
            });
        } finally {
            if (secret != null) Password.clear(secret);
            if (approverPassword != null) Password.clear(approverPassword);
        }
    }

    /** Signs in a second person for an approval; they must hold the permission. */
    private static Employee verify(AppState data, String username, char[] password, Permission permission) {
        Employee approver = new AuthenticationService(new EmployeeManager(data)).login(username, password);
        if (!approver.hasPermission(permission))
            throw new SecurityException("A manager or owner must approve this.");
        return approver;
    }

    // ================= CUSTOMERS AT THE TILL =================

    public record CustomerView(int id, String fullName, String phone, String email, boolean member,
                               int points, String tier) {
        @Override public String toString() {
            return fullName + " | " + phone + (member ? " | " + points + " pts" : "");
        }
    }

    /** Active customers whose name or phone contains the text. */
    public List<CustomerView> findCustomers(StaffSession session, String nameOrPhone) {
        AppState snapshot = state.getCurrentState();
        Workspace work = new Workspace(snapshot, resolve(snapshot, session, PROCESS_SALE), clock);
        if (nameOrPhone == null || nameOrPhone.isBlank()) return List.of();
        return work.customers.searchActive(nameOrPhone).stream().map(c -> view(work, c)).toList();
    }

    /** Registers a customer and, if asked, enrols them in loyalty. */
    public CustomerView registerCustomer(StaffSession session, String fullName, String phone, String email,
                                         boolean joinLoyalty) throws IOException {
        return state.update(data -> {
            Workspace work = new Workspace(data, resolve(data, session, PROCESS_SALE), clock);
            if (joinLoyalty && !data.getCoffeeShop().getSettings().isLoyaltyEnabled())
                throw new IllegalStateException("Loyalty is turned off in the shop settings.");
            Customer customer = work.customers.saveProfile(null, fullName, phone, email);
            if (joinLoyalty) work.loyalty.enrollCustomer(customer.getCustomerId());
            work.writeBack();
            return view(work, customer);
        });
    }

    /** Updates an existing customer's profile and optionally enrols them in loyalty. */
    public CustomerView updateCustomer(StaffSession session, int customerId, String fullName, String phone,
                                       String email, boolean joinLoyalty) throws IOException {
        return state.update(data -> {
            Workspace work = new Workspace(data, resolve(data, session, PROCESS_SALE), clock);
            if (joinLoyalty && !data.getCoffeeShop().getSettings().isLoyaltyEnabled())
                throw new IllegalStateException("Loyalty is turned off in the shop settings.");
            Customer customer = work.customers.saveProfile(customerId, fullName, phone, email);
            if (joinLoyalty && work.loyalty.findAccount(customer.getCustomerId()) == null)
                work.loyalty.enrollCustomer(customer.getCustomerId());
            work.writeBack();
            return view(work, customer);
        });
    }

    private static CustomerView view(Workspace work, Customer customer) {
        LoyaltyAccount account = work.loyalty.findAccount(customer.getCustomerId());
        return new CustomerView(customer.getCustomerId(), customer.getFullName(), customer.getPhone(),
                customer.getEmail(), account != null, account == null ? 0 : account.getPointsBalance(),
                account == null ? "" : account.getTier().name());
    }

    /** Issued receipts, newest first. */
    public List<Receipt> receipts(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        resolve(snapshot, session, PROCESS_SALE, PROCESS_REFUND);
        List<Receipt> receipts = new ArrayList<>(snapshot.getReceipts());
        receipts.sort(Comparator.comparing(Receipt::getIssuedAt).thenComparingInt(Receipt::getReceiptNumber).reversed());
        return List.copyOf(receipts);
    }

    private static OrderItem item(Workspace work, Map<String, Product> products, Cart.Line line) {
        Product product = products.get(line.productId());
        if (product == null || !work.menu.isProductAvailable(line.productId()))
            throw new IllegalArgumentException((product == null ? "That item" : product.getName())
                    + " is sold out or no longer on the menu.");
        OrderItem item = new OrderItem(work.ids.nextId(IdGenerator.Category.TRANSACTION_LINE), product,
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

    private static DrinkOption findOption(MenuItem drink, String optionId) {
        for (OptionGroup group : drink.getOptionGroups()) {
            for (DrinkOption option : group.getOptions()) {
                if (option.getOptionId().equals(optionId)) return option;
            }
        }
        throw new IllegalArgumentException("That extra is no longer offered.");
    }

    // ================= ALERTS =================

    /**
     * Mohamed's notifications for this person, highest priority first: low stock, expiring
     * and expired lots for stock staff, and ready orders for cashiers and baristas. They are
     * worked out from the saved stock and kitchen records each time, so they never go stale
     * and nothing extra needs saving.
     */
    public List<notification.Notification> alerts(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        Employee actor = resolve(snapshot, session);
        notification.NotificationManager inbox = new notification.NotificationManager();
        if (actor.hasPermission(MANAGE_INVENTORY)) {
            Workspace work = new Workspace(snapshot, actor, clock);
            new notification.NotificationService(inbox, snapshot::getKitchenTickets, work.inventory)
                    .checkInventoryAlerts(snapshot.getCoffeeShop().getSettings().getExpiryWarningDays());
        }
        if (actor.hasPermission(PROCESS_SALE) || actor.hasPermission(PREPARE_ORDER)) {
            var orders = new notification.NotificationService(inbox, snapshot::getKitchenTickets);
            for (KitchenTicket ticket : snapshot.getKitchenTickets())
                if (ticket.getStatus() == OrderStatus.READY) orders.notifyOrderReady(Integer.toString(ticket.getOrderId()));
        }
        List<notification.Notification> all = new ArrayList<>(inbox.getAllNotifications());
        all.sort(Comparator.comparing(notification.Notification::getPriority).reversed()
                .thenComparing(notification.Notification::getCreatedAt));
        return List.copyOf(all);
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
                // Ahmed's ReturnService checks the limits and pays out; Moaz's inventory puts
                // sealed retail goods back on the shelf. Prepared drinks are never restocked.
                Workspace work = new Workspace(data, actor, clock);
                work.setApprover(approver);
                List<ReturnRequest.RequestedItem> requested = new ArrayList<>();
                for (ReturnItem item : plan.items()) {
                    SaleItem line = sale.getItems().stream()
                            .filter(l -> l.getSaleLineId() == item.getOriginalSaleLineId()).findFirst().orElseThrow();
                    boolean restock = work.inventory.canRestock(sale, line, item.getReturnedQuantity());
                    requested.add(new ReturnRequest.RequestedItem(line.getSaleLineId(),
                            item.getReturnedQuantity(), restock));
                }
                Return refund;
                try {
                    refund = work.returns.processReturn(actor, approver,
                            new ReturnRequest(1, sale.getTransactionId(), quote.reason(), requested), method);
                } catch (IllegalStateException declined) {
                    throw new IllegalStateException("The refund was declined. Nothing was recorded.");
                }
                data.addTransaction(refund);
                work.writeBack();
                work.loyalty.adjustPointsForReturn(refund, sale);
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
