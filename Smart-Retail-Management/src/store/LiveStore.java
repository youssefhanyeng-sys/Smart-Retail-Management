package store;

import Setup.CoffeeShop;
import Shifts.AuditLog;
import authentication_and_security.AuthenticationService;
import authentication_and_security.Employee;
import authentication_and_security.EmployeeManager;
import authentication_and_security.Owner;
import authentication_and_security.Password;
import authentication_and_security.Permission;
import business_errors.BusinessException.BusinessCode;
import business_errors.BusinessException;
import customer_loyalty.Customer;
import customer_loyalty.LoyaltyAccount;
import discount.DiscountPolicy;
import discount.DiscountService;
import kitchen.KitchenService.PreparationLine;
import kitchen.KitchenService.PreparationTicket;
import kitchen.KitchenService;
import kitchen.KitchenTicket;
import notification.Notification;
import notification.NotificationManager;
import notification.NotificationService;
import order.MenuService;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import order.OrderType;
import order.SelectedOption;
import payment.CardPayment;
import payment.CashPayment;
import payment.DigitalWalletPayment;
import payment.PaymentMethod;
import payment.PaymentResult;
import persistence.AppState;
import persistence.StateCoordinator;
import product.DrinkOption;
import product.DrinkVariant;
import product.MenuItem;
import product.OptionGroup;
import product.Product;
import receipt.Receipt;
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
        CoffeeShop shop = state.getCurrentState().getCoffeeShop();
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
            synchronized (state) {
                AppState data = state.startChange();
                if (data.getCoffeeShop() == null || data.getCoffeeShop().getSettings() == null)
                    throw new IllegalStateException("Configure the store before creating staff accounts.");
                if (!data.getEmployees().isEmpty()) throw new BusinessException(BusinessCode.SETUP_COMPLETE);
                String id = Integer.toString(data.nextId(IdGenerator.Category.EMPLOYEE));
                Owner owner = new Owner(id, fullName, phone, email, username, ZERO, LocalDate.now(clock), secret);
                data.addEmployee(owner);
                data.log(owner, AuditLog.Action.ADD, id);
                state.saveChange(data);
            }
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
    public static class Catalog {
        private final MenuService menu;
        private final String currency;
        private final List<DiscountView> discounts;
        private final BigDecimal pointValue;

        public Catalog(MenuService menu, String currency, List<DiscountView> discounts,
                BigDecimal pointValue) {
            this.menu = menu;
            this.currency = currency;
            this.discounts = List.copyOf(discounts);
            this.pointValue = pointValue;
        }

        public MenuService getMenu() {
            return menu;
        }

        public String getCurrency() {
            return currency;
        }

        public List<DiscountView> getDiscounts() {
            return discounts;
        }

        public BigDecimal getPointValue() {
            return pointValue;
        }
    }

    /** A discount a cashier can pick; {@code needsApproval} means a manager must confirm it. */
    public static class DiscountView {
        private final int policyId;
        private final String name;
        private final String description;
        private final boolean needsApproval;

        public DiscountView(int policyId, String name, String description, boolean needsApproval) {
            this.policyId = policyId;
            this.name = name;
            this.description = description;
            this.needsApproval = needsApproval;
        }

        public int getPolicyId() {
            return policyId;
        }

        public String getName() {
            return name;
        }

        public String getDescription() {
            return description;
        }

        public boolean needsApproval() {
            return needsApproval;
        }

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
            DiscountService.Result result = work.discounts.applyDiscount(work.actor, order, cart.getDiscountPolicyId());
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
            synchronized (state) {
                AppState data = state.startChange();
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
                state.saveChange(data);
                return receipt;
            }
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

    public static class CustomerView {
        private final int id;
        private final String fullName;
        private final String phone;
        private final String email;
        private final boolean member;
        private final int points;
        private final String tier;

        public CustomerView(int id, String fullName, String phone, String email, boolean member, int points,
                String tier) {
            this.id = id;
            this.fullName = fullName;
            this.phone = phone;
            this.email = email;
            this.member = member;
            this.points = points;
            this.tier = tier;
        }

        public int getId() {
            return id;
        }

        public String getFullName() {
            return fullName;
        }

        public String getPhone() {
            return phone;
        }

        public String getEmail() {
            return email;
        }

        public boolean isMember() {
            return member;
        }

        public int getPoints() {
            return points;
        }

        public String getTier() {
            return tier;
        }

        @Override public String toString() {
            return fullName + " | " + phone + (member ? " | " + points + " pts" : "");
        }
    }

    /** Active customers whose name or phone contains the text. */
    public List<CustomerView> findCustomers(StaffSession session, String nameOrPhone) {
        AppState snapshot = state.getCurrentState();
        Workspace work = new Workspace(snapshot, resolve(snapshot, session, PROCESS_SALE), clock);
        if (nameOrPhone == null || nameOrPhone.isBlank()) return List.of();
        List<CustomerView> result = new ArrayList<>();
        for (Customer customer : work.customers.searchActive(nameOrPhone)) {
            result.add(view(work, customer));
        }
        return Collections.unmodifiableList(result);
    }

    /** Registers a customer and, if asked, enrols them in loyalty. */
    public CustomerView registerCustomer(StaffSession session, String fullName, String phone, String email,
                                         boolean joinLoyalty) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Workspace work = new Workspace(data, resolve(data, session, PROCESS_SALE), clock);
            if (joinLoyalty && !data.getCoffeeShop().getSettings().isLoyaltyEnabled())
                throw new IllegalStateException("Loyalty is turned off in the shop settings.");
            Customer customer = work.customers.saveProfile(null, fullName, phone, email);
            if (joinLoyalty) work.loyalty.enrollCustomer(customer.getCustomerId());
            work.writeBack();
            CustomerView result = view(work, customer);
            state.saveChange(data);
            return result;
        }
    }

    /** Updates an existing customer's profile and optionally enrols them in loyalty. */
    public CustomerView updateCustomer(StaffSession session, int customerId, String fullName, String phone,
                                       String email, boolean joinLoyalty) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Workspace work = new Workspace(data, resolve(data, session, PROCESS_SALE), clock);
            if (joinLoyalty && !data.getCoffeeShop().getSettings().isLoyaltyEnabled())
                throw new IllegalStateException("Loyalty is turned off in the shop settings.");
            Customer customer = work.customers.saveProfile(customerId, fullName, phone, email);
            if (joinLoyalty && work.loyalty.findAccount(customer.getCustomerId()) == null)
                work.loyalty.enrollCustomer(customer.getCustomerId());
            work.writeBack();
            CustomerView result = view(work, customer);
            state.saveChange(data);
            return result;
        }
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
        receipts.sort(new Comparator<Receipt>() {
            @Override
            public int compare(Receipt first, Receipt second) {
                int result = second.getIssuedAt().compareTo(first.getIssuedAt());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(second.getReceiptNumber(), first.getReceiptNumber());
            }
        });
        return List.copyOf(receipts);
    }

    private static OrderItem item(Workspace work, Map<String, Product> products, Cart.Line line) {
        Product product = products.get(line.getProductId());
        if (product == null || !work.menu.isProductAvailable(line.getProductId()))
            throw new IllegalArgumentException((product == null ? "That item" : product.getName())
                    + " is sold out or no longer on the menu.");
        OrderItem item = new OrderItem(work.ids.nextId(IdGenerator.Category.TRANSACTION_LINE), product,
                BigDecimal.valueOf(line.getQuantity()), line.getNotes());
        if (product instanceof MenuItem) {
            MenuItem drink = (MenuItem) product;
            DrinkVariant size = line.getVariantId() == null ? drink.getAvailableVariants().getFirst()
                    : drink.findVariant(line.getVariantId());
            if (size == null) throw new IllegalArgumentException("Choose an available size.");
            item.selectVariant(size);
            for (Map.Entry<String, Integer> choice : line.getOptions().entrySet()) {
                item.addOption(new SelectedOption(findOption(drink, choice.getKey()), choice.getValue()));
            }
        } else if (!line.getOptions().isEmpty() || line.getVariantId() != null) {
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
    public List<Notification> alerts(StaffSession session) {
        AppState snapshot = state.getCurrentState();
        Employee actor = resolve(snapshot, session);
        NotificationManager inbox = new NotificationManager();
        if (actor.hasPermission(MANAGE_INVENTORY)) {
            Workspace work = new Workspace(snapshot, actor, clock);
            new NotificationService(inbox, snapshot.getKitchenTickets(), work.inventory)
                    .checkInventoryAlerts(snapshot.getCoffeeShop().getSettings().getExpiryWarningDays());
        }
        if (actor.hasPermission(PROCESS_SALE) || actor.hasPermission(PREPARE_ORDER)) {
            NotificationService orders = new NotificationService(inbox, snapshot.getKitchenTickets());
            for (KitchenTicket ticket : snapshot.getKitchenTickets())
                if (ticket.getStatus() == OrderStatus.READY) orders.notifyOrderReady(Integer.toString(ticket.getOrderId()));
        }
        List<Notification> all = new ArrayList<>(inbox.getAllNotifications());
        all.sort(new Comparator<Notification>() {
            @Override
            public int compare(Notification first, Notification second) {
                int result = second.getPriority().compareTo(first.getPriority());
                if (result != 0) {
                    return result;
                }
                return first.getCreatedAt().compareTo(second.getCreatedAt());
            }
        });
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
                lines.add(PreparationLine.from(line));
            }
            board.add(new PreparationTicket(ticket.getTicketId(), ticket.getOrderNumber(), ticket.getPickupName(),
                    ticket.getTableNumber(), ticket.getStatus(), ticket.getQueuedAt(), order.getCustomerNotes(), lines));
        }
        board.sort(new Comparator<PreparationTicket>() {
            @Override
            public int compare(PreparationTicket first, PreparationTicket second) {
                int result = first.getQueuedAt().compareTo(second.getQueuedAt());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(first.getTicketId(), second.getTicketId());
            }
        });
        return List.copyOf(board);
    }

    /**
     * Moves a ticket one stage: waiting to preparing, preparing to ready, ready to
     * handed over. {@code shown} is the stage the screen displayed; a stale screen is refused.
     */
    public OrderStatus advanceTicket(StaffSession session, int ticketId, OrderStatus shown) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = resolve(data, session);
            int actorId = parseId(actor.getEmployeeId());
            KitchenTicket ticket = null;
            for (KitchenTicket kitchenTicket : data.getKitchenTickets()) {
                if (kitchenTicket.getTicketId() == ticketId) {
                    ticket = kitchenTicket;
                    break;
                }
            }
            if (ticket == null) {
                throw new IllegalArgumentException("Unknown ticket " + ticketId + ".");
            }
            Order order = null;
            for (Order candidate : data.getOrders()) {
                if (candidate.getOrderId() == ticket.getOrderId()) {
                    order = candidate;
                    break;
                }
            }
            if (order == null) {
                throw new IllegalStateException("The ticket's order is missing.");
            }
            if (shown != null && shown != ticket.getStatus())
                throw new IllegalStateException("This ticket has already changed.");
            if (order.getStatus() != ticket.getStatus())
                throw new IllegalStateException("Order and ticket are out of sync.");
            switch (ticket.getStatus()) {
                case PAID:
                    resolve(data, session, PREPARE_ORDER);
                    ticket.assignBarista(actorId);
                    ticket.startPreparation();
                    order.changeStatus(OrderStatus.PREPARING);
                    break;
                case PREPARING:
                    resolve(data, session, PREPARE_ORDER);
                    if (ticket.getAssignedBaristaId() != actorId)
                        throw new SecurityException("Only the barista who started this order can mark it ready.");
                    ticket.markReady();
                    order.changeStatus(OrderStatus.READY);
                    break;
                case READY:
                    resolve(data, session, PROCESS_SALE, PREPARE_ORDER);
                    ticket.markCompleted();
                    order.changeStatus(OrderStatus.COMPLETED);
                    break;
                default:
                    throw new IllegalStateException("This ticket is already closed.");
            }
            OrderStatus result = ticket.getStatus();
            state.saveChange(data);
            return result;
        }
    }

    // ================= REFUNDS =================

    public static class RefundLine {
        private final int saleLineId;
        private final String description;
        private final BigDecimal sold;
        private final BigDecimal returned;

        public RefundLine(int saleLineId, String description, BigDecimal sold, BigDecimal returned) {
            this.saleLineId = saleLineId;
            this.description = description;
            this.sold = sold;
            this.returned = returned;
        }

        public int getSaleLineId() {
            return saleLineId;
        }

        public String getDescription() {
            return description;
        }

        public BigDecimal getSold() {
            return sold;
        }

        public BigDecimal getReturned() {
            return returned;
        }

        public BigDecimal remaining() { return sold.subtract(returned); }
    }

    public static class RefundableSale {
        private final Receipt receipt;
        private final OrderStatus status;
        private final String paymentMethod;
        private final List<RefundLine> lines;
        private final BigDecimal refunded;

        public RefundableSale(Receipt receipt, OrderStatus status, String paymentMethod,
                List<RefundLine> lines, BigDecimal refunded) {
            this.receipt = receipt;
            this.status = status;
            this.paymentMethod = paymentMethod;
            this.lines = List.copyOf(lines);
            this.refunded = refunded;
        }

        public Receipt getReceipt() {
            return receipt;
        }

        public OrderStatus getStatus() {
            return status;
        }

        public String getPaymentMethod() {
            return paymentMethod;
        }

        public List<RefundLine> getLines() {
            return lines;
        }

        public BigDecimal getRefunded() {
            return refunded;
        }
    }

    public static class RefundQuote {
        private final int receiptNumber;
        private final int saleId;
        private final int previousReturns;
        private final Map<Integer, BigDecimal> quantities;
        private final String reason;
        private final BigDecimal amount;
        private final String paymentMethod;

        public RefundQuote(int receiptNumber, int saleId, int previousReturns,
                Map<Integer, BigDecimal> quantities, String reason, BigDecimal amount,
                String paymentMethod) {
            this.receiptNumber = receiptNumber;
            this.saleId = saleId;
            this.previousReturns = previousReturns;
            this.quantities = Map.copyOf(quantities);
            this.reason = reason;
            this.amount = amount;
            this.paymentMethod = paymentMethod;
        }

        public int getReceiptNumber() {
            return receiptNumber;
        }

        public int getSaleId() {
            return saleId;
        }

        public int getPreviousReturns() {
            return previousReturns;
        }

        public Map<Integer, BigDecimal> getQuantities() {
            return quantities;
        }

        public String getReason() {
            return reason;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public String getPaymentMethod() {
            return paymentMethod;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof RefundQuote)) {
                return false;
            }
            RefundQuote other = (RefundQuote) object;
            return receiptNumber == other.receiptNumber
                    && saleId == other.saleId
                    && previousReturns == other.previousReturns
                    && Objects.equals(quantities, other.quantities)
                    && Objects.equals(reason, other.reason)
                    && Objects.equals(amount, other.amount)
                    && Objects.equals(paymentMethod, other.paymentMethod);
        }

        @Override
        public int hashCode() {
            return Objects.hash(receiptNumber, saleId, previousReturns, quantities, reason, amount, paymentMethod);
        }
    }

    private static class RefundPlan {
        private final RefundQuote quote;
        private final Sale sale;
        private final List<ReturnItem> items;

        private RefundPlan(RefundQuote quote, Sale sale, List<ReturnItem> items) {
            this.quote = quote;
            this.sale = sale;
            this.items = List.copyOf(items);
        }

        public RefundQuote getQuote() {
            return quote;
        }

        public Sale getSale() {
            return sale;
        }

        public List<ReturnItem> getItems() {
            return items;
        }
    }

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
                returned.put(item.getOriginalSaleLineId(),
                        returned.getOrDefault(item.getOriginalSaleLineId(), BigDecimal.ZERO).add(item.getReturnedQuantity()));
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
        return planRefund(snapshot, receiptNumber, quantities, reason).getQuote();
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
            synchronized (state) {
                AppState data = state.startChange();
                Employee actor = resolve(data, session, PROCESS_REFUND);
                Employee approver = new AuthenticationService(new EmployeeManager(data))
                        .login(approverUsername, secret);
                if (!approver.hasPermission(APPROVE_REFUND))
                    throw new SecurityException("A manager or owner must approve refunds.");
                // An owner answers only to themselves, so an owner may confirm their own refund
                // with their password. Everyone else needs a second person.
                if (approver.getEmployeeId().equals(actor.getEmployeeId()) && !(approver instanceof Owner))
                    throw new SecurityException("A different manager or the owner must approve your refund.");
                RefundPlan plan = planRefund(data, quote.getReceiptNumber(), quote.getQuantities(), quote.getReason());
                if (!plan.getQuote().equals(quote))
                    throw new IllegalStateException("This sale changed since the review. Review the refund again.");
                Sale sale = plan.getSale();
                PaymentResult original = sale.getPayment();
                PaymentMethod method;
                switch (original.getPaymentMethod()) {
                    case "CASH":
                        method = new CashPayment(ZERO);
                        break;
                    case "CARD":
                        method = new CardPayment(original.getReference(), externallyApproved);
                        break;
                    case "DIGITAL_WALLET":
                        method = new DigitalWalletPayment("Wallet", original.getReference(),
                            externallyApproved);
                        break;
                    default:
                        throw new IllegalStateException("Unsupported payment method.");
                }
                // Ahmed's ReturnService checks the limits and pays out; Moaz's inventory puts
                // sealed retail goods back on the shelf. Prepared drinks are never restocked.
                Workspace work = new Workspace(data, actor, clock);
                work.setApprover(approver);
                List<ReturnRequest.RequestedItem> requested = new ArrayList<>();
                for (ReturnItem item : plan.getItems()) {
                    SaleItem line = null;
                    for (SaleItem saleItem : sale.getItems()) {
                        if (saleItem.getSaleLineId() == item.getOriginalSaleLineId()) {
                            line = saleItem;
                            break;
                        }
                    }
                    if (line == null) {
                        throw new java.util.NoSuchElementException("No value present");
                    }
                    boolean restock = work.inventory.canRestock(sale, line, item.getReturnedQuantity());
                    requested.add(new ReturnRequest.RequestedItem(line.getSaleLineId(),
                            item.getReturnedQuantity(), restock));
                }
                Return refund;
                try {
                    refund = work.returns.processReturn(actor, approver,
                            new ReturnRequest(1, sale.getTransactionId(), quote.getReason(), requested), method);
                } catch (IllegalStateException declined) {
                    throw new IllegalStateException("The refund was declined. Nothing was recorded.");
                }
                data.addTransaction(refund);
                work.writeBack();
                work.loyalty.adjustPointsForReturn(refund, sale);
                state.saveChange(data);
                return refund;
            }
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
        BigDecimal amount = ZERO;
        for (ReturnItem returnItem : items) {
            amount = amount.add(returnItem.getRefundAmount());
        }
        if (amount.signum() <= 0) throw new IllegalArgumentException("Nothing left to refund on those lines.");
        if (refunded.add(amount).compareTo(sale.getTotal()) > 0)
            throw new IllegalStateException("The refund would exceed what the customer paid.");
        RefundQuote quote = new RefundQuote(receiptNumber, sale.getTransactionId(), history.size(),
                quantities, reason.strip(), amount, sale.getPayment().getPaymentMethod());
        return new RefundPlan(quote, sale, List.copyOf(items));
    }

    private static Receipt receipt(AppState data, int receiptNumber) {
        for (Receipt receipt : data.getReceipts()) {
            if (receipt.getReceiptNumber() == receiptNumber) {
                return receipt;
            }
        }
        throw new IllegalArgumentException("No receipt " + receiptNumber + ".");
    }

    private static Sale sale(AppState data, Receipt receipt) {
        for (Transaction transaction : data.getTransactions()) {
            if (transaction instanceof Sale && ((Sale) transaction).getTransactionId() == receipt.getSaleId()) {
                Sale sale = (Sale) transaction;
                return sale;
            }
        }
        throw new IllegalStateException("The sale for this receipt is missing.");
    }

    private static Order order(AppState data, Sale sale) {
        for (Order candidate : data.getOrders()) {
            if (candidate.getOrderId() == sale.getOrderId()) {
                return candidate;
            }
        }
        throw new IllegalStateException("The order for this sale is missing.");
    }

    private static List<Return> returns(AppState data, Sale sale) {
        List<Return> result = new ArrayList<>();
        for (Transaction transaction : data.getTransactions()) {
            if (transaction instanceof Return && ((Return) transaction).getOriginalSaleId() == sale.getTransactionId()) {
                Return refund = (Return) transaction;
                result.add(refund);
            }
        }
        result.sort(new Comparator<Return>() {
            @Override
            public int compare(Return first, Return second) {
                int result = first.getTimestamp().compareTo(second.getTimestamp());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(first.getTransactionId(), second.getTransactionId());
            }
        });
        return result;
    }
}
