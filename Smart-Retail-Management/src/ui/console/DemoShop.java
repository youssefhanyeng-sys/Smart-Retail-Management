package ui.console;

import authentication_and_security.Employee;
import authentication_and_security.Barista;
import authentication_and_security.Cashier;
import authentication_and_security.Manager;
import authentication_and_security.Owner;
import authentication_and_security.Permission;
import customer_loyalty.Customer;
import customer_loyalty.LoyaltyService;
import discount.DiscountPolicy;
import discount.DiscountService;
import discount.DiscountType;
import inventory.*;
import kitchen.KitchenService;
import reporting.training.TrainingReports;
import transaction.Transaction;
import java.util.function.Predicate;
import kitchen.KitchenTicket;
import order.*;
import payment.PaymentMethod;
import payment.CashPayment;
import payment.PaymentStatus;
import product.*;
import receipt.Receipt;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.returns.ReturnService;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

import static authentication_and_security.Permission.*;
import static java.math.BigDecimal.*;
import static util.IdGenerator.Category.*;

/** Single-threaded training session. No live store, staff login or external payment gateway. */
public final class DemoShop {
    record Purchase(Order order, Sale sale, Receipt receipt, PaymentMethod method) {}

    private final IdGenerator ids;
    private final LoyaltyService loyalty;
    private final Manager manager;
    private final Cashier cashier;
    private final Barista barista;
    private final Owner owner;
    private final int cashierId, managerId, baristaId;
    private final InventoryManager stock;
    private final ProductManager catalog;
    private final KitchenService kitchen;
    private final DiscountService discounts;
    private final TrainingRules trainingRules;
    private final String beansId;
    private final Map<String, String> stockIds;
    private final DrinkVariant regularVariant;
    private final DrinkVariant largeVariant;
    private final MenuItem coffee;
    private final DrinkOption shot;
    private final List<Return> refunds = new ArrayList<>();
    private final ReturnService returns = new ReturnService();
    private final Map<Integer, Purchase> purchases = new LinkedHashMap<>();
    private final List<OrderView> cancelled = new ArrayList<>();
    private final Map<String, String> supplies = new TreeMap<>(Map.of("beans", "g", "cookies", "pcs"));
    final MenuService menu;

    public DemoShop(IdGenerator ids, LoyaltyService loyalty) {
        this.ids = ids;
        this.loyalty = loyalty;
        cashierId = ids.nextId(EMPLOYEE);
        managerId = ids.nextId(EMPLOYEE);
        baristaId = ids.nextId(EMPLOYEE);
        LocalDate today = LocalDate.now();
        cashier = new Cashier(String.valueOf(cashierId), "Training Cashier", "0001", "cashier@example.invalid",
                "cashier", ZERO, today, temporaryPassword());
        manager = new Manager(String.valueOf(managerId), "Training Manager", "0002", "manager@example.invalid",
                "manager", ZERO, today, temporaryPassword());
        barista = new Barista(String.valueOf(baristaId), "Training Barista", "0003", "barista@example.invalid",
                "barista", ZERO, today, temporaryPassword());
        owner = new Owner(String.valueOf(ids.nextId(EMPLOYEE)), "Training Owner", "0004", "owner@example.invalid",
                "owner", ZERO, today, temporaryPassword());
        var clock = Clock.systemDefaultZone();
        kitchen = new KitchenService(ids, this::authorizedId);
        trainingRules = new TrainingRules();
        discounts = new DiscountService(trainingRules, clock);
        stock = new InventoryManager(clock, ids, (actor, p) -> authorizedId(actor, p) > 0);
        catalog = new ProductManager((actor, p) -> authorizedId(actor, p) > 0);
        menu = new MenuService(catalog, stock);
        beansId = generatedId(STOCK_ITEM);
        String cookiesId = generatedId(STOCK_ITEM);
        stockIds = Map.of("beans", beansId, "cookies", cookiesId);
        stock.addStockItem(manager, new StockItem(beansId, "Beans", MeasurementUnit.GRAM,
                valueOf(100), valueOf(1000), false));
        stock.addStockItem(manager, new StockItem(cookiesId, "Cookies", MeasurementUnit.PIECE,
                valueOf(5), valueOf(20), false));
        receive("beans", 1000);
        receive("cookies", 20);
        String categoryId = generatedId(PRODUCT_CATEGORY);
        catalog.addCategory(manager, new Category(categoryId, "Cafe", ""));
        coffee = new MenuItem(String.valueOf(ids.nextId(PRODUCT)), "COF", "Coffee", "", categoryId,
                valueOf(50), null, 3);
        regularVariant = addSize("Regular", 50, 10);
        largeVariant = addSize("Large", 65, 15);
        shot = new DrinkOption(generatedId(DRINK_OPTION), "Extra shot", TEN, 1,
                List.of(new RecipeAdjustment(beansId, valueOf(5))));
        coffee.addOptionGroup(new OptionGroup(generatedId(OPTION_GROUP), "Extras", 0, 1, false, List.of(shot)));
        catalog.addProduct(manager, coffee);
        catalog.addProduct(manager, new UnitProduct(String.valueOf(ids.nextId(PRODUCT)),
                "CK", "Cookie", "", categoryId, valueOf(25), null, cookiesId));
    }

    private String generatedId(IdGenerator.Category category) {
        return Integer.toString(ids.nextId(category));
    }

    private static char[] temporaryPassword() {
        return UUID.randomUUID().toString().toCharArray();
    }

    private int authorizedId(Employee actor, Permission p) {
        if (actor == null || !actor.hasPermission(p)) return 0;
        if (actor == cashier && (p == PROCESS_SALE || p == PROCESS_REFUND)) return cashierId;
        if (actor == barista && p == PREPARE_ORDER) return baristaId;
        if (actor == manager && (p == MANAGE_INVENTORY || p == MANAGE_PRODUCTS
                || p == MANAGE_RECIPES || p == APPROVE_DISCOUNT || p == APPROVE_REFUND
                || p == VIEW_REPORTS)) return managerId;
        return 0;
    }

    private final class TrainingRules implements DiscountService.Rules {
        private final DiscountPolicy offer = new DiscountPolicy(ids.nextId(DISCOUNT_POLICY), "Training offer",
                DiscountType.PERCENTAGE, TEN, ZERO, LocalDate.now().minusDays(1),
                LocalDate.now().plusYears(1), true, true);
        public int authorizedId(Employee actor, Permission permission) {
            return DemoShop.this.authorizedId(actor, permission);
        }
        public boolean hasPermission(int id, Permission p) {
            return (id == cashierId && p == PROCESS_SALE) || (id == managerId && p == APPROVE_DISCOUNT);
        }
        public DiscountPolicy findPolicy(int id) { return id == offer.getPolicyId() ? offer : null; }
        public BigDecimal cashierLimit(Order order) { return ZERO; }
    }

    private DrinkVariant addSize(String size, int price, int grams) {
        Recipe recipe = new Recipe(generatedId(RECIPE), size + " coffee");
        recipe.addIngredient(new RecipeItem(beansId, valueOf(grams)));
        DrinkVariant variant = new DrinkVariant(generatedId(DRINK_VARIANT), size, valueOf(price), recipe);
        coffee.addVariant(variant);
        return variant;
    }

    void receive(String key, int quantity) {
        if (!supplies.containsKey(key) || quantity <= 0) throw new IllegalArgumentException("Invalid delivery");
        BigDecimal cost = key.equals("beans") ? new BigDecimal("0.50") : TEN;
        stock.addBatch(manager, new StockBatch(String.valueOf(ids.nextId(STOCK_BATCH)), stockIds.get(key), null,
                valueOf(quantity), cost, LocalDate.now(), null));
    }

    List<String> inventory() {
        List<String> rows = new ArrayList<>();
        supplies.forEach((key, unit) -> rows.add(key + ": " + stock.getAvailableQuantity(stockIds.get(key))
                + " " + unit + " | suggested reorder " + stock.suggestReorderQuantity(stockIds.get(key))));
        for (var alert : stock.getLowStockAlerts()) rows.add(alert.getMessage());
        return rows;
    }

    void toggle(String id) {
        Product product = catalog.findProduct(id);
        catalog.setAvailability(manager, id, !product.isAvailable());
    }

    public MenuService menu() { return menu; }

    public Order draft(Customer customer) {
        int id = ids.nextId(ORDER);
        Order order = new Order(id, id, customer.getFullName(), cashierId, OrderType.TAKEAWAY, ZERO);
        if (!customer.isGuest()) order.setCustomerId(customer.getCustomerId());
        return order;
    }

    void add(Order order, String productId, int quantity, boolean large, boolean extra, String notes) {
        Product product = catalog.findProduct(productId);
        addLine(order, productId, quantity, notes,
                product == coffee ? (large ? largeVariant : regularVariant) : null,
                product == coffee && extra ? List.of(new SelectedOption(shot, 1)) : List.of());
    }

    public void addLine(Order order, String productId, int quantity, String notes,
                        DrinkVariant variant, List<SelectedOption> options) {
        Product product = catalog.findProduct(productId);
        if (!menu.isProductAvailable(productId)) throw new IllegalArgumentException("Product unavailable.");
        OrderItem item = new OrderItem(ids.nextId(TRANSACTION_LINE), product, valueOf(quantity), notes);
        if (variant != null) item.selectVariant(variant);
        for (SelectedOption option : options) item.addOption(option);
        order.addItem(item);
    }

    String coffeeId() { return coffee.getProductId(); }

    public void clearOffer(Order order) {
        discounts.removeDiscount(order);
    }

    public void applyOffer(Order order) {
        if (discounts.applyDiscount(cashier, order, trainingRules.offer.getPolicyId()) == DiscountService.Result.APPROVAL_REQUIRED) {
            discounts.approveDiscount(manager, order);
        }
    }

    public void check(Order order) {
        if (order.getStatus() != OrderStatus.DRAFT) throw new IllegalStateException("Order already closed.");
        if (order.getCustomerId() > 0 && !loyalty.isActiveCustomer(order.getCustomerId()))
            throw new IllegalArgumentException("Customer inactive. Select another customer or guest.");
        if (!stock.canFulfill(order)) throw new IllegalStateException("Insufficient stock or empty basket.");
        if (!discounts.validateDiscount(order)) throw new IllegalStateException("Discount needs approval.");
    }

    public static CashPayment cashPayment(String input) {
        String amount = input.strip();
        if (!amount.matches("[0-9]{1,12}([.][0-9]{1,2})?"))
            throw new NumberFormatException("Enter cash with up to two decimal places.");
        return new CashPayment(new BigDecimal(amount));
    }

    public Receipt pay(Order order, PaymentMethod method) {
        check(order);
        var payment = method.pay(order.calculateTotal());
        if (payment.getStatus() != PaymentStatus.APPROVED) throw new IllegalArgumentException("Payment declined.");
        int saleId = ids.nextId(TRANSACTION);
        var plan = stock.planConsumption(order, saleId, cashierId);
        List<SaleItem> items = new ArrayList<>();
        for (OrderItem line : order.getItems()) {
            BigDecimal cost = plan.getMovements().stream()
                    .filter(m -> m.getSaleLineId().equals(String.valueOf(line.getLineId())))
                    .map(StockMovement::getTotalCost).reduce(ZERO, BigDecimal::add);
            var size = line.getSelectedVariant();
            // The training menu has whole-pound prices, a single 10% offer and zero tax.
            BigDecimal discount = order.getDiscountPolicyId() == 0 ? ZERO : line.calculateSubtotal().movePointLeft(1);
            items.add(new SaleItem(line.getLineId(), Integer.parseInt(line.getProduct().getProductId()),
                    line.getProduct().getName(), size == null ? "" : size.getSizeName(),
                    line.getOptions().isEmpty() ? "" : shot.getName(), line.getQuantity(),
                    line.calculateUnitPrice(), discount, ZERO, cost));
        }
        var now = LocalDateTime.now();
        Sale sale = new Sale(saleId, cashierId, now, order.getOrderId(), order.getCustomerId(), 0, items, payment);
        Receipt receipt = new Receipt(ids.nextId(RECEIPT), sale, order.getOrderNumber(), order.getPickupName(),
                "Demo cashier", "Smart Coffee", "", "EGP", now);
        order.changeStatus(OrderStatus.PAID);
        stock.applyMovements(plan);
        if (order.requiresPreparation()) kitchen.enqueueOrder(order, 0);
        else order.changeStatus(OrderStatus.COMPLETED);
        if (order.getCustomerId() > 0) loyalty.awardPoints(sale);
        purchases.put(receipt.getReceiptNumber(), new Purchase(order, sale, receipt, method));
        refreshTier(order.getCustomerId());
        return receipt;
    }

    List<KitchenTicket> pending() { return kitchen.getPendingTickets(); }

    public List<KitchenService.PreparationTicket> preparationBoard() {
        return kitchen.getPreparationBoard(barista);
    }

    OrderStatus advance(int ticketId) {
        return advance(ticketId, null);
    }

    // A button from an older board must never advance the next stage.
    public OrderStatus advance(int ticketId, OrderStatus displayedStatus) {
        var ticket = pending().stream().filter(t -> t.getTicketId() == ticketId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown pending ticket"));
        if (displayedStatus != null && displayedStatus != ticket.getStatus())
            throw new IllegalStateException("This ticket has already changed.");
        switch (ticket.getStatus()) {
            case PAID -> {
                kitchen.assignTicket(barista, ticketId);
                kitchen.startOrder(barista, ticketId);
                return OrderStatus.PREPARING;
            }
            case PREPARING -> {
                kitchen.markOrderReady(barista, ticketId);
                return OrderStatus.READY;
            }
            case READY -> {
                kitchen.completeOrder(cashier, ticket.getOrderId());
                return OrderStatus.COMPLETED;
            }
            default -> throw new IllegalStateException("Ticket already closed");
        }
    }

    List<Purchase> history() { return List.copyOf(purchases.values()); }

    /** Return only issued snapshots, newest first. Reprinting never replays checkout. */
    public List<Receipt> receipts() {
        return purchases.values().stream().map(Purchase::receipt).toList().reversed();
    }

    public boolean hasReceipts() { return !purchases.isEmpty(); }

    /** Read-only snapshots. Financial values for posted orders come from the issued receipt. */
    public record OrderLine(String product, BigDecimal quantity, BigDecimal subtotal, String notes) {}

    public record OrderView(int id, int number, String pickup, OrderType type, OrderStatus status,
                            LocalDateTime created, LocalDateTime paid, LocalDateTime completed,
                            List<OrderLine> lines, String notes, BigDecimal subtotal, BigDecimal discount,
                            BigDecimal tax, BigDecimal total, int receiptNumber, BigDecimal refunded) {
        public OrderView { lines = List.copyOf(lines); }
    }

    private OrderView snapshot(Order order, Receipt receipt, BigDecimal refunded) {
        var lines = new ArrayList<OrderLine>();
        Map<Integer, String> instructions = new HashMap<>();
        for (OrderItem item : order.getItems()) {
            if (receipt != null) {
                instructions.put(item.getLineId(), item.getSpecialInstructions());
                continue;
            }
            String description = item.getProduct().getName();
            if (item.getSelectedVariant() != null) description += " · " + item.getSelectedVariant().getSizeName();
            for (var option : item.getOptions())
                description += " + " + option.getQuantity() + " × " + option.getOption().getName();
            lines.add(new OrderLine(description, item.getQuantity(), item.calculateSubtotal(),
                    item.getSpecialInstructions()));
        }
        if (receipt != null) {
            for (SaleItem sold : receipt.getItems()) {
                String description = sold.getProductName();
                if (!sold.getVariantDescription().isBlank()) description += " · " + sold.getVariantDescription();
                if (!sold.getSelectedOptions().isBlank()) description += " + " + sold.getSelectedOptions();
                lines.add(new OrderLine(description, sold.getQuantity(), sold.getGrossAmount(),
                        instructions.getOrDefault(sold.getSaleLineId(), "")));
            }
        }
        return new OrderView(order.getOrderId(), order.getOrderNumber(), order.getPickupName(),
                order.getType(), order.getStatus(), order.getCreatedAt(), order.getPaidAt(), order.getCompletedAt(),
                lines, order.getCustomerNotes(),
                receipt == null ? order.calculateSubtotal() : receipt.getSubtotal(),
                receipt == null ? order.calculateDiscount() : receipt.getDiscount(),
                receipt == null ? order.calculateTax() : receipt.getTax(),
                receipt == null ? order.calculateTotal() : receipt.getTotal(),
                receipt == null ? 0 : receipt.getReceiptNumber(), refunded);
    }

    public List<OrderView> orderHistory(Order draft) {
        var result = new ArrayList<>(cancelled);
        for (Purchase purchase : purchases.values()) {
            result.add(snapshot(purchase.order(), purchase.receipt(), refundedAmount(purchase.sale())));
        }
        result.sort(Comparator.comparingInt(OrderView::id).reversed());
        if (draft != null && draft.getStatus() == OrderStatus.DRAFT && !draft.getItems().isEmpty())
            result.add(0, snapshot(draft, null, ZERO));
        return List.copyOf(result);
    }

    public void cancelDraft(Order draft) {
        draft.cancel();
        if (!draft.getItems().isEmpty()) cancelled.add(snapshot(draft, null, ZERO));
    }

    private BigDecimal refundedAmount(Sale sale) {
        return returnedItems(sale).stream().map(ReturnItem::getRefundAmount).reduce(ZERO, BigDecimal::add);
    }

    public record CustomerOrder(int orderNumber, int receiptNumber, LocalDateTime issuedAt,
                                OrderStatus status, BigDecimal total, BigDecimal refunded) {}

    public List<CustomerOrder> customerHistory(int customerId) {
        if (customerId <= 0 || !loyalty.isActiveCustomer(customerId))
            throw new IllegalArgumentException("Select an active customer.");
        return purchases.values().stream()
                .filter(p -> p.sale().getCustomerId() == customerId)
                .map(p -> new CustomerOrder(p.order().getOrderNumber(), p.receipt().getReceiptNumber(),
                        p.receipt().getIssuedAt(), p.order().getStatus(), p.sale().getTotal(),
                        refundedAmount(p.sale())))
                .toList().reversed();
    }

    // Count qualifying training purchases only from enrollment onwards.
    private void refreshTier(int customerId) {
        if (customerId == 0) return;
        var account = loyalty.findAccount(customerId);
        if (account == null) return;
        BigDecimal spend = ZERO;
        for (Purchase p : purchases.values()) {
            Sale sale = p.sale();
            if (sale.getCustomerId() != customerId || !loyalty.earnedOnSale(sale.getTransactionId())) continue;
            spend = spend.add(sale.getNetRevenue());
            for (var item : returnedItems(sale)) spend = spend.subtract(item.getRefundAmountBeforeTax());
        }
        account.updateTier(spend);
    }

    Purchase purchase(int receipt) {
        Purchase found = purchases.get(receipt);
        if (found == null) throw new IllegalArgumentException("Unknown receipt");
        return found;
    }

    private List<ReturnItem> returnedItems(Sale sale) {
        return refunds.stream().filter(r -> r.getOriginalSaleId() == sale.getTransactionId())
                .flatMap(r -> r.getItems().stream()).toList();
    }

    public record ReturnLine(int id, String description, int sold, int returned) {
        public int remaining() { return sold - returned; }
    }

    public record ReturnSale(Receipt receipt, OrderStatus status, List<ReturnLine> lines,
                             List<Return> history, BigDecimal refunded) {
        public ReturnSale {
            lines = List.copyOf(lines);
            history = List.copyOf(history);
        }
    }

    public ReturnSale returnSale(int receipt) {
        var purchase = purchase(receipt);
        var sale = purchase.sale();
        List<Return> history = refunds.stream()
                .filter(r -> r.getOriginalSaleId() == sale.getTransactionId()).toList().reversed();
        Map<Integer, Integer> returned = new HashMap<>();
        for (Return refund : history) {
            for (var item : refund.getItems()) {
                returned.merge(item.getOriginalSaleLineId(), item.getReturnedQuantity().intValueExact(), Integer::sum);
            }
        }
        var lines = sale.getItems().stream().map(item -> {
            int id = item.getSaleLineId();
            String label = item.getProductName();
            if (!item.getVariantDescription().isBlank()) label += " · " + item.getVariantDescription();
            if (!item.getSelectedOptions().isBlank()) label += " + " + item.getSelectedOptions();
            return new ReturnLine(id, label, item.getQuantity().intValueExact(), returned.getOrDefault(id, 0));
        }).toList();
        return new ReturnSale(purchase.receipt(), purchase.order().getStatus(), lines, history, refundedAmount(sale));
    }

    public record RefundQuote(int receipt, int saleId, int priorLines, Map<Integer, Integer> quantities,
                              String reason, BigDecimal amount, BigDecimal tax, int points) {
        public RefundQuote { quantities = Map.copyOf(quantities); }
    }

    private record RefundPlan(RefundQuote quote, List<ReturnItem> items) {}

    private RefundPlan planRefund(int receipt, Map<Integer, Integer> quantities, String reason) {
        var purchase = purchase(receipt);
        if (purchase.order().getStatus() != OrderStatus.COMPLETED)
            throw new IllegalStateException("Complete delivery before a return.");
        Sale sale = purchase.sale();
        if (quantities.isEmpty()) throw new IllegalArgumentException("Select at least one quantity.");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Return reason required");
        var previous = returnedItems(sale);
        List<ReturnItem> items = new ArrayList<>();
        for (SaleItem line : sale.getItems()) {
            Integer quantity = quantities.get(line.getSaleLineId());
            if (quantity != null)
                items.add(returns.calculateReturnItem(line, previous, valueOf(quantity), false));
        }
        if (items.size() != quantities.size()) throw new IllegalArgumentException("Unknown sale line");
        BigDecimal amount = items.stream().map(ReturnItem::getRefundAmount).reduce(ZERO, BigDecimal::add);
        BigDecimal tax = items.stream().map(ReturnItem::getReversedTax).reduce(ZERO, BigDecimal::add);
        if (amount.signum() <= 0) throw new IllegalArgumentException("No refundable amount.");
        // Reverse points once on the retained spend, even when several lines are returned together.
        BigDecimal retained = sale.getNetRevenue().subtract(previous.stream()
                .map(ReturnItem::getRefundAmountBeforeTax).reduce(ZERO, BigDecimal::add));
        int reversal = loyalty.earnedOnSale(sale.getTransactionId())
                ? loyalty.calculateEarnedPointsForSpend(retained)
                    - loyalty.calculateEarnedPointsForSpend(retained.subtract(amount.subtract(tax))) : 0;
        return new RefundPlan(new RefundQuote(receipt, sale.getTransactionId(), previous.size(),
                quantities, reason.strip(), amount, tax, reversal), items);
    }

    public RefundQuote quoteRefund(int receipt, Map<Integer, Integer> quantities, String reason) {
        return planRefund(receipt, quantities, reason).quote();
    }

    /** Only the isolated training shop simulates a separate manager's approval. */
    public Return postRefund(RefundQuote quote, boolean simulateApproval) {
        if (!simulateApproval || authorizedId(cashier, PROCESS_REFUND) != cashierId
                || authorizedId(manager, APPROVE_REFUND) != managerId || managerId == cashierId)
            throw new SecurityException("A separate manager must approve the refund.");
        var purchase = purchase(quote.receipt());
        var sale = purchase.sale();
        if (quote.priorLines() != returnedItems(sale).size())
            throw new IllegalStateException("Return history changed. Review the remaining quantities.");
        var plan = planRefund(quote.receipt(), quote.quantities(), quote.reason());
        if (!plan.quote().equals(quote)) throw new IllegalStateException("Refund quote changed. Review again.");
        var account = quote.points() == 0 ? null : loyalty.findAccount(sale.getCustomerId());
        if (quote.points() > 0 && (account == null || account.getPointsBalance() < quote.points()))
            throw new IllegalStateException("Insufficient points for this reversal.");
        var result = purchase.method().refund(quote.amount(), sale.getPayment().getReference());
        Return refund = new Return(ids.nextId(TRANSACTION), cashierId, LocalDateTime.now(),
                sale.getTransactionId(), managerId, quote.reason(), 0, plan.items(), result);
        if (account != null) account.redeemPoints(quote.points());
        refunds.add(refund);
        refreshTier(sale.getCustomerId());
        return refund;
    }

    public TrainingReports reports(Predicate<Permission> session) {
        return new TrainingReports(() -> {
            List<Transaction> records = new ArrayList<>();
            purchases.values().forEach(p -> records.add(p.sale()));
            records.addAll(refunds);
            return List.copyOf(records);
        }, permission -> session.test(permission) && owner.hasPermission(permission));
    }

    public String report() {
        var totals = reports(p -> p == VIEW_REPORTS).generate(LocalDate.MIN, LocalDate.MAX).totals();
        return "Orders: " + totals.orders() + " | Sales: " + totals.collected() + " | Refunds: " + totals.refunded()
                + " | Net: " + totals.netCollected() + " | Cost of goods: " + totals.cost() + " EGP";
    }
}
