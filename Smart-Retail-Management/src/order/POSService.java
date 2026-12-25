package order;

import authentication_and_security.Employee;
import customer_loyalty.Customer;
import discount.DiscountService;
import inventory.InventoryManager;
import inventory.StockMovement;
import kitchen.KitchenService;
import payment.*;
import product.DrinkVariant;
import product.Product;
import receipt.Receipt;
import receipt.ReceiptService;
import transaction.sale.*;
import util.IdGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

public final class POSService {

    // ================= CASHIER SESSION =================

    public static class Session {
        private final int cashierId;
        private final int shiftId;
        private final String cashierName;
        private final String store;
        private final String address;
        private final String currency;

        public Session(int cashierId, int shiftId, String cashierName, String store, String address,
                String currency) {
            if (cashierId <= 0 ||
                    shiftId < 0 ||
                    cashierName == null ||
                    cashierName.isBlank() ||
                    store == null ||
                    store.isBlank() ||
                    currency == null ||
                    currency.isBlank()) {

                throw new IllegalArgumentException(
                        "Invalid session");
            }
            this.cashierId = cashierId;
            this.shiftId = shiftId;
            this.cashierName = cashierName;
            this.store = store;
            this.address = address;
            this.currency = currency;
        }

        public int getCashierId() {
            return cashierId;
        }

        public int getShiftId() {
            return shiftId;
        }

        public String getCashierName() {
            return cashierName;
        }

        public String getStore() {
            return store;
        }

        public String getAddress() {
            return address;
        }

        public String getCurrency() {
            return currency;
        }
    }

    // ================= EXTERNAL DEPENDENCIES =================

    public interface Context {

        Session requireCashier(Employee actor);

        int tableNumber(int sessionId);

        int productNumber(String catalogId);

        boolean activeCustomer(int customerId);

        /** The time stamped on a sale. A store with its own clock overrides this. */
        default LocalDateTime now() {
            return LocalDateTime.now();
        }
    }

    // ================= ATTRIBUTES =================

    private final Context context;

    private final IdGenerator ids;

    private final MenuService menu;

    private final InventoryManager inventory;

    private final DiscountService discounts;

    private final KitchenService kitchen;

    private final ReceiptService receiptService;

    private final BigDecimal taxRate;

    private final Map<Integer, Order> orders =
            new HashMap<>();

    private final Map<Sale, Receipt> receipts =
            new HashMap<>();

    // ================= CONSTRUCTOR =================

    public POSService(
            Context context,
            IdGenerator ids,
            MenuService menu,
            InventoryManager inventory,
            DiscountService discounts,
            KitchenService kitchen,
            ReceiptService receiptService,
            BigDecimal taxRate) {

        this.context = Objects.requireNonNull(context);

        this.ids = Objects.requireNonNull(ids);

        this.menu = Objects.requireNonNull(menu);

        this.inventory = Objects.requireNonNull(inventory);

        this.discounts = Objects.requireNonNull(discounts);

        this.kitchen = Objects.requireNonNull(kitchen);

        this.receiptService =
                Objects.requireNonNull(receiptService);

        if (taxRate == null ||
                taxRate.signum() < 0) {

            throw new IllegalArgumentException(
                    "Invalid tax rate");
        }

        this.taxRate = taxRate;
    }

    // ================= CREATE ORDER =================

    public Order createOrder(
            Employee cashier,
            String name,
            OrderType type) {

        Session session =
                context.requireCashier(cashier);

        int id = ids.nextId(
                IdGenerator.Category.ORDER);

        Order order = new Order(
                id,
                id,
                name,
                session.getCashierId(),
                type,
                taxRate
        );

        orders.put(id, order);

        return order;
    }

    // ================= FIND ORDER =================

    public Order findOrder(int id) {

        Order order = orders.get(id);

        if (order == null) {

            throw new IllegalArgumentException(
                    "Unknown order");
        }

        return order;
    }

    // ================= DRAFT VALIDATION =================

    private boolean draft(Order order) {

        return order != null &&

                orders.get(order.getOrderId()) == order &&

                order.getStatus() == OrderStatus.DRAFT;
    }

    // ================= ATTACH CUSTOMER =================

    public void attachCustomer(
            Order order,
            Customer customer) {

        if (!draft(order)) {

            throw new IllegalStateException(
                    "Draft required");
        }

        Objects.requireNonNull(customer);

        if (!customer.isGuest() &&
                !context.activeCustomer(
                        customer.getCustomerId())) {

            throw new IllegalArgumentException(
                    "Inactive customer");
        }

        order.setCustomerId(
                customer.getCustomerId());
    }

    // ================= PRODUCT VALIDATION =================

    private boolean current(OrderItem line) {

        if (line == null) {
            return false;
        }

        boolean onMenu = false;

        for (Product product : menu.getAvailableProducts()) {
            if (product == line.getProduct()) {
                onMenu = true;
            }
        }

        return onMenu &&
                line.calculateUnitPrice()
                        .compareTo(line.calculateCurrentUnitPrice()) == 0;
    }

    // ================= ADD ORDER ITEM =================

    public void addOrderItem(
            Order order,
            OrderItem item) {

        if (!draft(order)) {

            throw new IllegalStateException(
                    "Draft required");
        }

        if (!current(item)) {

            throw new IllegalArgumentException(
                    "Unavailable item or changed price");
        }

        item.getRecipeRequirements();

        order.addItem(item);
    }

    // ================= VALIDATE ORDER =================

    public boolean validateOrder(Order order) {

        if (!draft(order) ||
                order.getItems().isEmpty()) {

            return false;
        }

        if (order.getCustomerId() > 0 &&
                !context.activeCustomer(
                        order.getCustomerId())) {

            return false;
        }

        if (order.getType() == OrderType.DINE_IN &&

                (order.getTableSessionId() <= 0 ||

                        context.tableNumber(
                                order.getTableSessionId()) <= 0)) {

            return false;
        }

        for (OrderItem item : order.getItems()) {
            if (!current(item)) {
                return false;
            }
        }

        return discounts.validateDiscount(order)

                && inventory.canFulfill(order);
    }

    // ================= CASHIER AUTHORIZATION =================

    private Session authorize(
            Employee actor,
            Order order) {

        Session session =
                context.requireCashier(actor);

        if (!draft(order) ||
                session.getCashierId() !=
                        order.getCashierId()) {

            throw new SecurityException(
                    "Cashier must own this draft");
        }

        return session;
    }

    // ================= CANCEL ORDER =================

    public void cancelDraft(
            Employee actor,
            Order order) {

        authorize(actor, order);

        order.cancel();
    }

    // ================= CHECKOUT =================

    public synchronized Sale checkout(
            Employee cashier,
            Order order,
            PaymentMethod payment) {

        // 1. Validate cashier

        Session session =
                authorize(cashier, order);

        Objects.requireNonNull(payment);

        // 2. Validate order

        if (!validateOrder(order)) {

            throw new IllegalStateException(
                    "Invalid order");
        }

        // 3. Resolve table number

        int table =
                order.getType() == OrderType.DINE_IN

                        ? context.tableNumber(
                        order.getTableSessionId())

                        : 0;

        // 4. Generate transaction identifiers

        int saleId = ids.nextId(
                IdGenerator.Category.TRANSACTION);

        int receiptId = ids.nextId(
                IdGenerator.Category.RECEIPT);

        // 5. Plan inventory consumption

        InventoryManager.ConsumptionPlan plan =
                inventory.planConsumption(
                        order,
                        saleId,
                        session.getCashierId()
                );

        // 6. Prepare sale items

        List<SaleItem> lines =
                saleLines(
                        order,
                        plan.getMovements()
                );

        // 7. Calculate final amount

        BigDecimal total =
                order.calculateTotal();

        // 8. Process payment

        PaymentResult paid =
                payment.pay(total);

        // 9. Validate payment result

        if (paid == null ||

                paid.getStatus() !=
                        PaymentStatus.APPROVED ||

                paid.getRequestedAmount()
                        .compareTo(total) != 0) {

            throw new IllegalStateException(
                    "Payment failed or amount differs");
        }

        // 10. Create immutable sale

        LocalDateTime now =
                context.now();

        Sale sale = new Sale(
                saleId,
                session.getCashierId(),
                now,
                order.getOrderId(),
                order.getCustomerId(),
                session.getShiftId(),
                lines,
                paid
        );

        // 11. Delegate receipt creation

        Receipt receipt =
                receiptService.createReceipt(
                        receiptId,
                        sale,
                        order,
                        session.getCashierName(),
                        session.getStore(),
                        session.getAddress(),
                        session.getCurrency()
                );

        // 12. Confirm payment on order

        order.changeStatus(OrderStatus.PAID);

        // 13. Deduct inventory

        inventory.applyMovements(plan);

        // 14. Create kitchen ticket if required

        if (order.requiresPreparation()) {

            kitchen.enqueueOrder(
                    order,
                    table
            );
        }

        // 15. Store receipt

        receipts.put(sale, receipt);

        return sale;
    }

    // ================= GENERATE RECEIPT =================

    public Receipt generateReceipt(Sale sale) {

        if (sale == null) {

            throw new IllegalArgumentException(
                    "Sale is required");
        }

        Receipt receipt = receipts.get(sale);

        if (receipt == null) {

            throw new IllegalArgumentException(
                    "Unknown sale");
        }

        return receipt;
    }

    // ================= BUILD SALE ITEMS =================

    private List<SaleItem> saleLines(
            Order order,
            List<StockMovement> movements) {

        Map<String, BigDecimal> costs =
                new HashMap<>();

        // Calculate historical cost for each line

        for (StockMovement move : movements) {

            costs.put(move.getSaleLineId(),
                    costs.getOrDefault(move.getSaleLineId(), BigDecimal.ZERO).add(move.getTotalCost()));
        }

        List<SaleItem> lines =
                new ArrayList<>();

        BigDecimal gross =
                order.calculateSubtotal();

        BigDecimal discount =
                order.calculateDiscount();

        BigDecimal tax =
                order.calculateTax();

        for (OrderItem item : order.getItems()) {

            BigDecimal price =
                    item.calculateSubtotal();

            // Allocate discount proportionally

            BigDecimal reduction =
                    share(discount, price, gross)

                            .max(discount.subtract(
                                    gross.subtract(price)));

            // Allocate tax after discount

            BigDecimal lineTax =
                    share(
                            tax,
                            price.subtract(reduction),
                            gross.subtract(discount)
                    );

            // Update remaining amounts

            gross = gross.subtract(price);

            discount = discount.subtract(reduction);

            tax = tax.subtract(lineTax);

            // Retrieve selected variant

            DrinkVariant variant =
                    item.getSelectedVariant();

            // Convert selected options into text

            List<String> optionNames = new ArrayList<>();

            for (SelectedOption option : item.getOptions()) {
                optionNames.add(option.getOption().getName()
                        + " x" + option.getQuantity());
            }

            String options = String.join(", ", optionNames);

            int id = item.getLineId();

            // Create historical sale line

            SaleItem saleItem = new SaleItem(
                    id,

                    context.productNumber(
                            item.getProduct().getProductId()),

                    item.getProduct().getName(),

                    variant == null
                            ? ""
                            : variant.getSizeName(),

                    options,

                    item.getQuantity(),

                    item.calculateUnitPrice(),

                    reduction,

                    lineTax,

                    costs.getOrDefault(
                            Integer.toString(id),
                            BigDecimal.ZERO)
            );

            lines.add(saleItem);
        }

        return lines;
    }

    // ================= PROPORTIONAL ALLOCATION =================

    private BigDecimal share(
            BigDecimal amount,
            BigDecimal part,
            BigDecimal remaining) {

        if (remaining.signum() == 0) {

            return BigDecimal.ZERO;
        }

        if (part.compareTo(remaining) == 0) {

            return amount;
        }

        return amount.multiply(part)
                .divide(
                        remaining,
                        16,
                        RoundingMode.DOWN
                );
    }
    // ================= POSTED SALES =================

    public List<Sale> getPostedSales() {

        return List.copyOf(receipts.keySet());
    }
}