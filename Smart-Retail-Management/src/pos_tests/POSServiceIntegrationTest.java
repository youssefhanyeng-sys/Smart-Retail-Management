package pos_tests;

import authentication_and_security.Barista;
import authentication_and_security.Cashier;
import authentication_and_security.Employee;
import authentication_and_security.Manager;
import authentication_and_security.Permission;

import discount.*;

import inventory.*;

import kitchen.KitchenService;

import order.*;

import payment.*;

import product.*;

import receipt.Receipt;
import receipt.ReceiptService;

import transaction.sale.Sale;
import transaction.sale.SaleItem;

import transaction.returns.*;

import util.IdGenerator;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

public class POSServiceIntegrationTest {

    // ================= TEST COUNTER =================

    private static int passed;

    // ================= TEST EMPLOYEES =================

    private static final Employee cashier = new Cashier("2", "cashier", "010", "cashier@example.test", "cashier",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());

    private static final Employee manager = new Manager("1", "manager", "010", "manager@example.test", "manager",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());

    private static final Employee guest = new Barista("5", "guest", "010", "guest@example.test", "guest",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());

    // ================= TEST DATE =================

    private static final LocalDate TODAY =
            LocalDate.of(2026, 12, 18);

    private static final Clock CLOCK = Clock.fixed(
            TODAY.atStartOfDay().toInstant(ZoneOffset.UTC),
            ZoneOffset.UTC
    );

    // ================= HELPER METHODS =================

    private static BigDecimal n(int value) {

        return BigDecimal.valueOf(value);
    }

    private static boolean amount(
            BigDecimal actual,
            int expected) {

        return actual.compareTo(n(expected)) == 0;
    }

    private static void check(
            boolean condition,
            String testName) {

        if (!condition) {

            throw new AssertionError(
                    "FAIL: " + testName
            );
        }

        passed++;

        System.out.println("PASS: " + testName);
    }

    private static void reject(
            Runnable action,
            String testName) {

        try {

            action.run();

        } catch (IllegalArgumentException
                 | IllegalStateException
                 | SecurityException exception) {

            check(true, testName);

            return;
        }

        throw new AssertionError(
                "FAIL: " + testName
        );
    }

    // ================= TEST AUTHORIZATION =================

    private static int authorize(
            Employee employee,
            Permission permission) {

        if (employee == cashier
                && (permission == Permission.PROCESS_SALE
                || permission == Permission.PROCESS_REFUND)) {

            return 1;
        }

        if (employee == manager
                && (permission == Permission.APPROVE_REFUND
                || permission == Permission.APPROVE_DISCOUNT
                || permission == Permission.MANAGE_INVENTORY
                || permission == Permission.MANAGE_PRODUCTS
                || permission == Permission.MANAGE_RECIPES)) {

            return 2;
        }

        return 0;
    }

    // ================= CREATE RETURN REQUEST =================

    private static ReturnRequest request(
            int requestId,
            Sale sale,
            SaleItem item,
            BigDecimal quantity,
            boolean restock) {

        return new ReturnRequest(
                requestId,
                sale.getTransactionId(),
                "Customer returned product",
                List.of(
                        new ReturnRequest.RequestedItem(
                                item.getSaleLineId(),
                                quantity,
                                restock
                        )
                )
        );
    }

    // ================= MAIN TEST =================

    public static void main(String[] args) {

        passed = 0;

        IdGenerator ids = new IdGenerator();

        // ================= CREATE INVENTORY =================

        InventoryManager inventory =
                new InventoryManager(
                        CLOCK,
                        ids,
                        (employee, permission) ->
                                authorize(employee, permission) > 0
                );

        inventory.addStockItem(
                manager,
                new StockItem(
                        "CUPS",
                        "Coffee mugs",
                        MeasurementUnit.PIECE,
                        n(1),
                        n(10),
                        false
                )
        );

        inventory.addBatch(
                manager,
                new StockBatch(
                        "BATCH-1",
                        "CUPS",
                        "PURCHASE-1",
                        n(2),
                        n(20),
                        TODAY.minusDays(2),
                        TODAY.plusDays(10)
                )
        );

        inventory.addBatch(
                manager,
                new StockBatch(
                        "BATCH-2",
                        "CUPS",
                        "PURCHASE-2",
                        n(4),
                        n(30),
                        TODAY.minusDays(1),
                        TODAY.plusDays(20)
                )
        );

        inventory.addStockItem(
                manager,
                new StockItem(
                        "BEANS",
                        "Coffee beans",
                        MeasurementUnit.GRAM,
                        n(10),
                        n(200),
                        true
                )
        );

        inventory.addBatch(
                manager,
                new StockBatch(
                        "BATCH-3",
                        "BEANS",
                        "PURCHASE-3",
                        n(100),
                        BigDecimal.ONE,
                        TODAY.minusDays(1),
                        TODAY.plusDays(30)
                )
        );

        check(
                amount(
                        inventory.getAvailableQuantity("CUPS"),
                        6
                ),
                "Initial retail inventory"
        );

        // ================= CREATE PRODUCT CATALOG =================

        ProductManager products =
                new ProductManager(
                        (employee, permission) ->
                                authorize(employee, permission) > 0
                );

        products.addCategory(
                manager,
                new Category(
                        "RETAIL",
                        "Retail products",
                        ""
                )
        );

        products.addCategory(
                manager,
                new Category(
                        "DRINKS",
                        "Coffee drinks",
                        ""
                )
        );

        UnitProduct mug = new UnitProduct(
                "101",
                "MUG-01",
                "Coffee mug",
                "",
                "RETAIL",
                n(100),
                null,
                "CUPS"
        );

        products.addProduct(manager, mug);

        Recipe recipe = new Recipe(
                "RECIPE-1",
                "Coffee recipe"
        );

        recipe.addIngredient(
                new RecipeItem(
                        "BEANS",
                        n(10)
                )
        );

        DrinkVariant regular = new DrinkVariant(
                "REGULAR",
                "Regular",
                n(40),
                recipe
        );

        MenuItem coffee = new MenuItem(
                "102",
                "COFFEE-01",
                "Coffee",
                "",
                "DRINKS",
                n(40),
                null,
                3
        );

        coffee.addVariant(regular);

        products.addProduct(manager, coffee);

        MenuService menu =
                new MenuService(
                        products,
                        inventory
                );

        check(
                menu.isProductAvailable("101"),
                "Retail product is available"
        );

        check(
                menu.isProductAvailable("102"),
                "Prepared drink is available"
        );

        // ================= CREATE DISCOUNT POLICY =================

        DiscountPolicy policy =
                new DiscountPolicy(
                        1,
                        "Ten percent discount",
                        DiscountType.PERCENTAGE,
                        n(10),
                        BigDecimal.ZERO,
                        TODAY,
                        TODAY.plusDays(1),
                        false,
                        true
                );

        DiscountService.Rules rules =
                new DiscountService.Rules() {

                    @Override
                    public int authorizedId(
                            Employee employee,
                            Permission permission) {

                        return authorize(
                                employee,
                                permission
                        );
                    }

                    @Override
                    public boolean hasPermission(
                            int employeeId,
                            Permission permission) {

                        if (employeeId == 1) {

                            return authorize(
                                    cashier,
                                    permission
                            ) == 1;
                        }

                        if (employeeId == 2) {

                            return authorize(
                                    manager,
                                    permission
                            ) == 2;
                        }

                        return false;
                    }

                    @Override
                    public DiscountPolicy findPolicy(int id) {

                        return id == 1
                                ? policy
                                : null;
                    }

                    @Override
                    public BigDecimal cashierLimit(Order order) {

                        return n(100);
                    }
                };

        DiscountService discounts =
                new DiscountService(rules, CLOCK);

        KitchenService kitchen =
                new KitchenService(
                        ids,
                        POSServiceIntegrationTest::authorize
                );

        ReceiptService receipts =
                new ReceiptService();

        // ================= CREATE POS CONTEXT =================

        POSService.Context posContext =
                new POSService.Context() {

                    @Override
                    public POSService.Session requireCashier(
                            Employee employee) {

                        if (employee != cashier) {

                            throw new SecurityException(
                                    "Unauthorized cashier"
                            );
                        }

                        return new POSService.Session(
                                1,
                                10,
                                "Ahmed",
                                "Smart Coffee",
                                "Cairo, Egypt",
                                "EGP"
                        );
                    }

                    @Override
                    public int tableNumber(int sessionId) {

                        return 5;
                    }

                    @Override
                    public int productNumber(String catalogId) {

                        return Integer.parseInt(catalogId);
                    }

                    @Override
                    public boolean activeCustomer(int customerId) {

                        return customerId == 0;
                    }
                };

        POSService pos = new POSService(
                posContext,
                ids,
                menu,
                inventory,
                discounts,
                kitchen,
                receipts,
                BigDecimal.ZERO
        );

        // ================= UNAUTHORIZED CHECKOUT =================

        reject(
                () -> pos.createOrder(
                        guest,
                        "Guest",
                        OrderType.TAKEAWAY
                ),
                "Reject unauthorized cashier"
        );

        // ================= CREATE RETAIL ORDER =================

        Order order = pos.createOrder(
                cashier,
                "Ahmed",
                OrderType.TAKEAWAY
        );

        check(
                order.getStatus() == OrderStatus.DRAFT,
                "Create draft retail order"
        );

        check(
                pos.findOrder(order.getOrderId()) == order,
                "Retrieve registered order"
        );

        OrderItem retailLine = new OrderItem(
                ids.nextId(
                        IdGenerator.Category.TRANSACTION_LINE
                ),
                mug,
                n(3),
                ""
        );

        pos.addOrderItem(
                order,
                retailLine
        );

        check(
                amount(order.calculateSubtotal(), 300),
                "Calculate retail subtotal"
        );

        check(
                pos.validateOrder(order),
                "Retail order passes validation"
        );

        // ================= APPLY DISCOUNT =================

        check(
                discounts.applyDiscount(
                        cashier,
                        order,
                        1
                ) == DiscountService.Result.APPLIED,
                "Apply discount through discount service"
        );

        check(
                amount(order.calculateDiscount(), 30),
                "Calculate ten percent discount"
        );

        check(
                amount(order.calculateTotal(), 270),
                "Correct discounted order total"
        );

        // ================= DECLINED PAYMENT =================

        boolean declined = false;

        try {

            declined = pos.checkout(
                    cashier,
                    order,
                    new CashPayment(n(100))
            ) == null;

        } catch (IllegalStateException
                 | IllegalArgumentException exception) {

            declined = true;
        }

        check(
                declined,
                "Reject insufficient cash payment"
        );

        check(
                order.getStatus() == OrderStatus.DRAFT,
                "Declined payment preserves draft order"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("CUPS"),
                        6
                ),
                "Declined payment preserves inventory"
        );

        check(
                pos.getPostedSales().isEmpty(),
                "Declined payment creates no posted sale"
        );

        // ================= SUCCESSFUL CHECKOUT =================

        Sale sale = pos.checkout(
                cashier,
                order,
                new CashPayment(n(300))
        );

        check(
                sale != null,
                "Successful checkout creates sale"
        );

        check(
                sale.getPayment().getStatus()
                        == PaymentStatus.APPROVED,
                "Cash payment approved"
        );

        check(
                amount(sale.getTotal(), 270),
                "Correct sale total"
        );

        check(
                amount(sale.getCostOfGoodsSold(), 70),
                "Preserve historical inventory cost"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("CUPS"),
                        3
                ),
                "Checkout deducts correct stock quantity"
        );

        check(
                inventory.getSaleMovements(
                        sale.getTransactionId()
                ).size() == 2,
                "Checkout records both original stock batches"
        );

        check(
                pos.getPostedSales().contains(sale),
                "Sale is registered in POS history"
        );

        check(
                order.getStatus() == OrderStatus.PAID
                        || order.getStatus()
                        == OrderStatus.COMPLETED,
                "Successful checkout updates order status"
        );

        reject(
                () -> pos.checkout(
                        cashier,
                        order,
                        new CashPayment(n(300))
                ),
                "Reject repeated checkout"
        );

        // ================= RECEIPT =================

        Receipt receipt =
                pos.generateReceipt(sale);

        check(
                receipt.getSaleId()
                        == sale.getTransactionId(),
                "Receipt references original sale"
        );

        check(
                amount(receipt.getTotal(), 270),
                "Receipt matches sale total"
        );

        check(
                receipt.getCashierName().equals("Ahmed"),
                "Receipt preserves cashier information"
        );

        check(
                receipt.getCurrency().equals("EGP"),
                "Receipt preserves currency"
        );

        check(
                kitchen.getPendingTickets().isEmpty(),
                "Retail sale creates no kitchen ticket"
        );

        // ================= CREATE RETURN SERVICE =================

        POSReturnContext returnContext =
                new POSReturnContext(
                        pos,
                        inventory,
                        POSServiceIntegrationTest::authorize,
                        employeeId ->
                                employeeId == 1 ? 10 : 0
                );

        ReturnService returns =
                new ReturnService(
                        returnContext,
                        ids
                );

        check(
                returnContext.findSale(
                        sale.getTransactionId()
                ) == sale,
                "Return context locates original sale"
        );

        SaleItem soldItem =
                sale.getItems().get(0);

        check(
                !returnContext.validReturnQuantity(
                        soldItem,
                        new BigDecimal("0.5")
                ),
                "Reject fractional retail return quantity"
        );

        check(
                returnContext.canRestock(
                        sale,
                        soldItem,
                        BigDecimal.ONE
                ),
                "Retail product is eligible for restoration"
        );

        // ================= FIRST PARTIAL REFUND =================

        ReturnRequest firstRequest = request(
                1001,
                sale,
                soldItem,
                BigDecimal.ONE,
                true
        );

        check(
                returns.validateReturn(firstRequest),
                "First partial return passes validation"
        );

        check(
                amount(
                        returns.calculateRefund(firstRequest),
                        90
                ),
                "Calculate correct partial refund"
        );

        reject(
                () -> returns.processReturn(
                        guest,
                        manager,
                        firstRequest,
                        new CashPayment(BigDecimal.ZERO)
                ),
                "Reject unauthorized refund operator"
        );

        Return firstReturn =
                returns.processReturn(
                        cashier,
                        manager,
                        firstRequest,
                        new CashPayment(BigDecimal.ZERO)
                );

        check(
                amount(firstReturn.getTotal(), 90),
                "Process first partial refund"
        );

        check(
                firstReturn.getRefundResult().getStatus()
                        == PaymentStatus.REFUNDED,
                "Successful refund payment"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("CUPS"),
                        4
                ),
                "Restore first returned product"
        );

        List<StockMovement> firstMovements =
                inventory.getReturnMovements(
                        firstReturn.getTransactionId()
                );

        check(
                firstMovements.size() == 1
                        && firstMovements.get(0)
                        .getBatchId().equals("BATCH-1"),
                "Restore to original batch"
        );

        check(
                amount(
                        firstMovements.get(0)
                                .getRecordedUnitCost(),
                        20
                ),
                "Preserve original restoration cost"
        );

        check(
                returns.isProcessed(
                        firstRequest.getRequestId()
                ),
                "Record processed return request"
        );

        reject(
                () -> returns.processReturn(
                        cashier,
                        manager,
                        firstRequest,
                        new CashPayment(BigDecimal.ZERO)
                ),
                "Reject duplicate return request"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("CUPS"),
                        4
                ),
                "Duplicate request preserves inventory"
        );

        // ================= RETURN REMAINING PRODUCTS =================

        ReturnRequest secondRequest = request(
                1002,
                sale,
                soldItem,
                n(2),
                true
        );

        Return secondReturn =
                returns.processReturn(
                        cashier,
                        manager,
                        secondRequest,
                        new CashPayment(BigDecimal.ZERO)
                );

        check(
                amount(secondReturn.getTotal(), 180),
                "Refund remaining products"
        );

        check(
                amount(
                        firstReturn.getTotal()
                                .add(secondReturn.getTotal()),
                        270
                ),
                "Cumulative refunds equal original payment"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("CUPS"),
                        6
                ),
                "Restore complete original retail stock"
        );

        check(
                inventory.getReturnMovements(
                        secondReturn.getTransactionId()
                ).size() == 2,
                "Second return restores remaining quantities across batches"
        );

        check(
                returns.getReturnHistory(
                        sale.getTransactionId()
                ).size() == 2,
                "Preserve both return transactions"
        );

        check(
                inventory.getRestorationHistory(
                        sale.getTransactionId()
                ).size() == 3,
                "Preserve cumulative stock restoration history"
        );

        ReturnRequest excessiveRequest = request(
                1003,
                sale,
                soldItem,
                BigDecimal.ONE,
                true
        );

        check(
                !returns.validateReturn(excessiveRequest),
                "Reject return after full refund"
        );

        check(
                amount(sale.getTotal(), 270)
                        && amount(receipt.getTotal(), 270),
                "Original sale and receipt remain unchanged"
        );

        check(
                !returns.requiresReconciliation(
                        sale.getTransactionId()
                ),
                "Successful refunds need no reconciliation"
        );

        // ================= PREPARED DRINK CHECKOUT =================

        Order coffeeOrder = pos.createOrder(
                cashier,
                "Mohamed",
                OrderType.TAKEAWAY
        );

        OrderItem coffeeLine = new OrderItem(
                ids.nextId(
                        IdGenerator.Category.TRANSACTION_LINE
                ),
                coffee,
                BigDecimal.ONE,
                ""
        );

        coffeeLine.selectVariant(regular);

        pos.addOrderItem(
                coffeeOrder,
                coffeeLine
        );

        Sale coffeeSale = pos.checkout(
                cashier,
                coffeeOrder,
                new CashPayment(n(40))
        );

        check(
                amount(coffeeSale.getTotal(), 40),
                "Prepared drink checkout"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("BEANS"),
                        90
                ),
                "Prepared drink consumes recipe ingredients"
        );

        check(
                kitchen.getPendingTickets().size() == 1,
                "Prepared drink creates kitchen ticket"
        );

        check(
                kitchen.getPendingTickets().get(0)
                        .getOrderId() == coffeeOrder.getOrderId(),
                "Kitchen ticket references correct order"
        );

        SaleItem soldCoffee =
                coffeeSale.getItems().get(0);

        check(
                !returnContext.canRestock(
                        coffeeSale,
                        soldCoffee,
                        BigDecimal.ONE
                ),
                "Prepared drink cannot be restocked"
        );

        ReturnRequest invalidDrinkReturn = request(
                1004,
                coffeeSale,
                soldCoffee,
                BigDecimal.ONE,
                true
        );

        check(
                !returns.validateReturn(invalidDrinkReturn),
                "Reject prepared drink restoration request"
        );

        ReturnRequest validDrinkReturn = request(
                1005,
                coffeeSale,
                soldCoffee,
                BigDecimal.ONE,
                false
        );

        check(
                returns.validateReturn(validDrinkReturn),
                "Allow drink refund without restocking"
        );

        Return drinkReturn =
                returns.processReturn(
                        cashier,
                        manager,
                        validDrinkReturn,
                        new CashPayment(BigDecimal.ZERO)
                );

        check(
                amount(drinkReturn.getTotal(), 40),
                "Process prepared drink refund"
        );

        check(
                amount(
                        inventory.getAvailableQuantity("BEANS"),
                        90
                ),
                "Drink refund does not recreate ingredients"
        );

        check(
                inventory.getReturnMovements(
                        drinkReturn.getTransactionId()
                ).isEmpty(),
                "Drink refund creates no stock restoration movement"
        );

        // ================= FINAL SUMMARY =================

        System.out.println(
                "--------------------------------"
        );

        System.out.println(
                "ALL " + passed
                        + " POS SERVICE INTEGRATION TESTS PASSED"
        );

        System.out.println(
                "--------------------------------"
        );

        System.out.println("RETAIL SALE SUMMARY:");

        System.out.println(
                "Original subtotal: "
                        + order.calculateSubtotal()
        );

        System.out.println(
                "Discount: "
                        + sale.getDiscount()
        );

        System.out.println(
                "Sale total: "
                        + sale.getTotal()
        );

        System.out.println(
                "Cost of goods sold: "
                        + sale.getCostOfGoodsSold()
        );

        System.out.println(
                "First refund: "
                        + firstReturn.getTotal()
        );

        System.out.println(
                "Second refund: "
                        + secondReturn.getTotal()
        );

        System.out.println(
                "Final retail stock: "
                        + inventory.getAvailableQuantity("CUPS")
        );

        System.out.println(
                "Final coffee beans stock: "
                        + inventory.getAvailableQuantity("BEANS")
        );
    }
}
