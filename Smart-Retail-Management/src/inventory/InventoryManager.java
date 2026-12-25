package inventory;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import authentication_and_security.PermissionCheck;
import order.Order;
import order.OrderItem;
import order.OrderStatus;
import product.*;
import transaction.Transaction;
import transaction.purchase.Purchase;
import transaction.purchase.PurchaseItem;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;

public final class InventoryManager {

    // ================= INVENTORY STORAGE =================

    private final Map<String, StockItem> items =
            new LinkedHashMap<>();

    private final Map<String, StockBatch> batches =
            new LinkedHashMap<>();

    private final Map<Integer, List<StockMovement>> posted =
            new LinkedHashMap<>();

    private final Set<Integer> postedOrders =
            new HashSet<>();

    private final Map<Integer, Order> postedSaleOrders =
            new LinkedHashMap<>();

    private final Map<Integer, List<StockMovement>> postedReturns =
            new LinkedHashMap<>();

    private final Map<Integer, List<StockMovement>> restoredBySale =
            new LinkedHashMap<>();

    private final Clock clock;

    private final IdGenerator ids;

    private final PermissionCheck allowed;

    private final List<StockMovement> ledger =
            new ArrayList<>();

    private long revision;

    // ================= CONSTRUCTOR =================

    public InventoryManager(
            Clock clock,
            IdGenerator ids,
            PermissionCheck allowed) {

        this.clock = Objects.requireNonNull(clock);

        this.ids = Objects.requireNonNull(ids);

        this.allowed = Objects.requireNonNull(allowed);
    }

    // ================= SHARED STATE =================

    /**
     * Loads this manager from the shop's saved records, so one command can work on
     * the AppState it was given. Every lot is loaded, including empty, expired and
     * future-dated ones, because refunds and write-offs must still find them. Sale
     * and return movements rebuild the history that refunds rely on.
     * Call this once, on a new manager, before any other method.
     */
    public synchronized void loadState(
            Collection<StockItem> stockItems,
            Collection<StockBatch> lots,
            Collection<StockMovement> history,
            Collection<? extends transaction.Transaction> transactions,
            Collection<Order> orders) {

        if (revision != 0 || !items.isEmpty() || !batches.isEmpty()) {
            throw new IllegalStateException("Inventory is already loaded");
        }
        for (StockItem item : stockItems) {
            if (items.putIfAbsent(item.getStockId(), item) != null) {
                throw new IllegalArgumentException("Duplicate stock ID");
            }
        }
        for (StockBatch lot : lots) {
            if (batches.putIfAbsent(lot.getBatchId(), copy(lot)) != null) {
                throw new IllegalArgumentException("Duplicate batch ID");
            }
        }
        Map<String, List<StockMovement>> byTransaction = new HashMap<>();
        for (StockMovement movement : history) {
            switch (movement.getType()) {
                case SALE:
                case RETURN:
                    if (!byTransaction.containsKey(movement.getTransactionId())) {
                        byTransaction.put(movement.getTransactionId(), new ArrayList<>());
                    }
                    byTransaction.get(movement.getTransactionId()).add(movement);
                    break;
                default:
                    ledger.add(movement);
                    break;
            }
        }
        Map<Integer, Order> ordersById = new HashMap<>();
        for (Order order : orders) ordersById.put(order.getOrderId(), order);
        for (Transaction transaction : transactions) {
            List<StockMovement> moved = byTransaction.getOrDefault(
                    Integer.toString(transaction.getTransactionId()), List.of());
            if (transaction instanceof Sale) {
                Sale sale = (Sale) transaction;
                posted.put(sale.getTransactionId(), List.copyOf(moved));
                postedOrders.add(sale.getOrderId());
                Order order = ordersById.get(sale.getOrderId());
                if (order != null) postedSaleOrders.put(sale.getTransactionId(), order);
            } else if (transaction instanceof Return) {
                Return refund = (Return) transaction;
                postedReturns.put(refund.getTransactionId(), List.copyOf(moved));
                int saleId = refund.getOriginalSaleId();
                if (!restoredBySale.containsKey(saleId)) {
                    restoredBySale.put(saleId, new ArrayList<>());
                }
                restoredBySale.get(saleId).addAll(moved);
            }
        }
        revision++;
    }

    /** Copies of every lot as it stands now, for writing back to the shop's records. */
    public synchronized List<StockBatch> getBatches() {
        List<StockBatch> result = new ArrayList<>();
        for (StockBatch batch : batches.values()) result.add(copy(batch));
        return result;
    }

    /** Stock items known to this manager, including any created during the command. */
    public synchronized List<StockItem> getStockItems() {
        return List.copyOf(items.values());
    }

    /** Every movement: purchases, waste and corrections, plus sale and return movements. */
    public synchronized List<StockMovement> getAllMovements() {
        List<StockMovement> result = new ArrayList<>(ledger);
        for (List<StockMovement> moved : posted.values()) result.addAll(moved);
        for (List<StockMovement> moved : postedReturns.values()) result.addAll(moved);
        return result;
    }

    // ================= PERMISSION VALIDATION =================

    private void requireManager(Employee actor) {

        if (actor == null
                || !allowed.isAllowed(
                actor,
                Permission.MANAGE_INVENTORY
        )) {

            throw new SecurityException(
                    "Inventory permission required"
            );
        }
    }

    // ================= STOCK ITEM MANAGEMENT =================

    public synchronized StockItem createStockItem(
            Employee actor, String name, MeasurementUnit baseUnit,
            BigDecimal reorderLevel, BigDecimal targetLevel, boolean perishable) {
        requireManager(actor);
        String id = Integer.toString(ids.nextId(IdGenerator.Category.STOCK_ITEM));
        StockItem item = new StockItem(id, name, baseUnit, reorderLevel, targetLevel, perishable);
        addStockItem(actor, item);
        return item;
    }

    public synchronized void addStockItem(
            Employee actor,
            StockItem item) {

        requireManager(actor);

        if (items.putIfAbsent(
                item.getStockId(),
                item
        ) != null) {

            throw new IllegalArgumentException(
                    "Duplicate stock ID"
            );
        }

        revision++;
    }

    private StockItem find(String id) {

        StockItem item = items.get(id);

        if (item == null) {

            throw new IllegalArgumentException(
                    "Unknown stock: " + id
            );
        }

        return item;
    }

    public synchronized void updateStockItem(
            Employee actor,
            StockItem item) {

        requireManager(actor);

        StockItem old = find(item.getStockId());

        if (old.getBaseUnit() != item.getBaseUnit()
                || old.isPerishable() != item.isPerishable()) {

            throw new IllegalArgumentException(
                    "Stock units and perishability must remain stable"
            );
        }

        items.put(item.getStockId(), item);

        revision++;
    }

    // ================= DEFENSIVE BATCH COPY =================

    private static StockBatch copy(StockBatch batch) {

        StockBatch result = new StockBatch(
                batch.getBatchId(),
                batch.getStockId(),
                batch.getPurchaseId(),
                batch.getInitialQuantity(),
                batch.getUnitCost(),
                batch.getReceivedDate(),
                batch.getExpiryDate()
        );

        BigDecimal used = batch.getInitialQuantity()
                .subtract(batch.getRemainingQuantity());

        if (used.signum() > 0) {

            result.deduct(used);
        }

        return result;
    }

    // ================= ADD STOCK BATCH =================

    public synchronized void addBatch(
            Employee actor,
            StockBatch batch) {

        requireManager(actor);

        StockItem item = find(batch.getStockId());

        if (item.isPerishable()
                && batch.getExpiryDate() == null) {

            throw new IllegalArgumentException(
                    "Expiry required"
            );
        }

        if (batch.getReceivedDate()
                .isAfter(LocalDate.now(clock))) {

            throw new IllegalArgumentException(
                    "Batch has not arrived"
            );
        }

        if (batches.putIfAbsent(
                batch.getBatchId(),
                copy(batch)
        ) != null) {

            throw new IllegalArgumentException(
                    "Duplicate batch ID"
            );
        }

        revision++;
    }

    // ================= AVAILABLE QUANTITY =================

    public synchronized BigDecimal getAvailableQuantity(
            String stockId) {

        find(stockId);

        return FefoPlanner.availableQuantity(
                stockId,
                batches.values(),
                LocalDate.now(clock)
        );
    }

    private boolean enough(
            Map<String, BigDecimal> demand) {

        for (Map.Entry<String, BigDecimal> entry : demand.entrySet()) {

            if (!items.containsKey(entry.getKey())
                    || getAvailableQuantity(entry.getKey())
                    .compareTo(entry.getValue()) < 0) {

                return false;
            }
        }

        return true;
    }

    // ================= RETAIL AVAILABILITY =================

    public synchronized boolean canSell(Product product) {

        if (!product.isSellable()
                || product instanceof MenuItem) {

            return false;
        }

        StockItem item =
                items.get(product.getStockId());

        if (item == null) {

            return false;
        }

        if (product instanceof WeightedProduct) {
            WeightedProduct weighted = (WeightedProduct) product;

            return item.getBaseUnit() == MeasurementUnit.GRAM
                    && getAvailableQuantity(item.getStockId())
                    .compareTo(
                            weighted.toBaseQuantity(
                                    new BigDecimal("0.001")
                            )
                    ) >= 0;
        }

        return item.getBaseUnit() == MeasurementUnit.PIECE
                && getAvailableQuantity(item.getStockId())
                .compareTo(BigDecimal.ONE) >= 0;
    }

    // ================= DRINK AVAILABILITY =================

    public synchronized boolean canPrepare(
            MenuItem drink,
            DrinkVariant variant) {

        if (!drink.isSellable()
                || variant == null
                || !variant.isAvailable()
                || drink.findVariant(
                variant.getVariantId()
        ) != variant) {

            return false;
        }

        return trySelection(
                drink,
                variant,
                new HashMap<>(),
                0,
                0,
                0
        );
    }

    private boolean trySelection(
            MenuItem drink,
            DrinkVariant variant,
            Map<String, Integer> choice,
            int groupIndex,
            int optionIndex,
            int count) {

        List<OptionGroup> groups =
                drink.getOptionGroups();

        if (groupIndex == groups.size()) {

            StockDemand demand = new StockDemand();

            try {

                demand.addMenuItem(
                        drink,
                        variant.getVariantId(),
                        choice,
                        BigDecimal.ONE
                );

            } catch (IllegalArgumentException exception) {

                return false;
            }

            return enough(demand.asMap());
        }

        OptionGroup group = groups.get(groupIndex);

        if (optionIndex == group.getOptions().size()) {

            return count >= group.getMinSelections()
                    && trySelection(
                    drink,
                    variant,
                    choice,
                    groupIndex + 1,
                    0,
                    0
            );
        }

        DrinkOption option =
                group.getOptions().get(optionIndex);

        int limit = option.isAvailable()
                ? Math.min(
                option.getMaxSelection(),
                group.getMaxSelections() - count
        )
                : 0;

        for (int n = 0; n <= limit; n++) {

            if (n > 0) {

                choice.put(option.getOptionId(), n);
            }

            boolean works = trySelection(
                    drink,
                    variant,
                    choice,
                    groupIndex,
                    optionIndex + 1,
                    count + n
            );

            choice.remove(option.getOptionId());

            if (works) {

                return true;
            }
        }

        return false;
    }

    // ================= STOCK REQUIREMENTS =================

    private Map<String, BigDecimal> requirements(
            OrderItem line) {

        Product product = line.getProduct();

        if (!(product instanceof MenuItem)) {

            MeasurementUnit unit =
                    product instanceof WeightedProduct
                            ? MeasurementUnit.GRAM
                            : MeasurementUnit.PIECE;

            if (find(product.getStockId())
                    .getBaseUnit() != unit) {

                throw new IllegalArgumentException(
                        "Incorrect retail stock unit"
                );
            }
        }

        StockDemand demand = new StockDemand();

        for (RecipeItem ingredient :
                line.getRecipeRequirements()) {

            find(ingredient.getStockId());

            demand.add(
                    ingredient.getStockId(),
                    ingredient.getRequiredQuantity()
            );
        }

        return demand.asMap();
    }

    public synchronized boolean canFulfill(Order order) {

        List<OrderItem> lines = order.getItems();

        if (lines.isEmpty()) {

            return false;
        }

        Map<String, BigDecimal> total =
                new LinkedHashMap<>();

        try {

            for (OrderItem line : lines) {

                Map<String, BigDecimal> needed = requirements(line);
                for (String stockId : needed.keySet()) {
                    total.put(stockId, total.getOrDefault(stockId, BigDecimal.ZERO).add(needed.get(stockId)));
                }
            }

        } catch (IllegalArgumentException exception) {

            return false;
        } catch (IllegalStateException exception) {

            return false;
        }

        return enough(total);
    }

    // ================= CONSUMPTION PLAN =================

    public final class ConsumptionPlan {

        private final InventoryManager owner =
                InventoryManager.this;

        private final long version = revision;

        private final Order order;

        private final Map<Integer, Map<String, BigDecimal>> demand;

        private final int saleId;

        private final LocalDate date;

        private final List<StockMovement> movements;

        private ConsumptionPlan(
                Order order,
                Map<Integer, Map<String, BigDecimal>> demand,
                int saleId,
                LocalDate date,
                List<StockMovement> movements) {

            this.order = order;

            this.demand = Map.copyOf(demand);

            this.saleId = saleId;

            this.date = date;

            this.movements = List.copyOf(movements);
        }

        public List<StockMovement> getMovements() {

            return movements;
        }
    }

    // ================= PLAN SALE CONSUMPTION =================

    public synchronized ConsumptionPlan planConsumption(
            Order order,
            int saleId,
            int actorId) {

        if (saleId <= 0
                || actorId <= 0
                || order.getCashierId() != actorId) {

            throw new IllegalArgumentException(
                    "Invalid sale or cashier"
            );
        }

        if (postedOrders.contains(order.getOrderId())
                || (order.getStatus() != OrderStatus.DRAFT
                && order.getStatus() != OrderStatus.PAID)) {

            throw new IllegalStateException(
                    "Order cannot be posted"
            );
        }

        if (posted.containsKey(saleId)
                || postedReturns.containsKey(saleId)) {

            throw new IllegalStateException(
                    "Transaction already posted"
            );
        }

        List<OrderItem> lines = order.getItems();

        if (lines.isEmpty()) {

            throw new IllegalArgumentException(
                    "Empty order"
            );
        }

        LocalDateTime now = LocalDateTime.now(clock);

        Map<String, StockBatch> working =
                new LinkedHashMap<>();

        for (StockBatch batch : batches.values()) {
            working.put(batch.getBatchId(), copy(batch));
        }

        Map<Integer, Map<String, BigDecimal>> demand =
                new LinkedHashMap<>();

        List<StockMovement> movements =
                new ArrayList<>();

        for (OrderItem line : lines) {

            demand.put(
                    line.getLineId(),
                    requirements(line)
            );

            List<FefoPlanner.Allocation> allocations = FefoPlanner.plan(
                    demand.get(line.getLineId()),
                    working.values(),
                    now.toLocalDate()
            );

            for (FefoPlanner.Allocation allocation : allocations) {

                working.get(allocation.getBatchId())
                        .deduct(allocation.getQuantity());

                int movementId = ids.nextId(
                        IdGenerator.Category.STOCK_MOVEMENT
                );

                movements.add(
                        new StockMovement(
                                Integer.toString(movementId),
                                allocation.getBatchId(),
                                Integer.toString(saleId),
                                Integer.toString(line.getLineId()),
                                Integer.toString(actorId),
                                MovementType.SALE,
                                allocation.getQuantity().negate(),
                                allocation.getUnitCost(),
                                now,
                                "Sale consumption"
                        )
                );
            }
        }

        return new ConsumptionPlan(
                order,
                demand,
                saleId,
                now.toLocalDate(),
                movements
        );
    }

    // ================= APPLY SALE CONSUMPTION =================

    public synchronized void applyMovements(
            ConsumptionPlan plan) {

        if (plan == null
                || plan.owner != this
                || plan.version != revision
                || posted.containsKey(plan.saleId)
                || postedReturns.containsKey(plan.saleId)
                || postedOrders.contains(plan.order.getOrderId())
                || !plan.date.equals(LocalDate.now(clock))) {

            throw new IllegalStateException(
                    "Stale, foreign or already applied plan"
            );
        }

        List<OrderItem> lines =
                plan.order.getItems();

        if (plan.order.getStatus() != OrderStatus.PAID
                || lines.size() != plan.demand.size()) {

            throw new IllegalStateException(
                    "An unchanged paid order is required"
            );
        }

        for (OrderItem line : lines) {

            if (!requirements(line).equals(
                    plan.demand.get(line.getLineId())
            )) {

                throw new IllegalStateException(
                        "Order demand changed after planning"
                );
            }
        }

        for (StockMovement movement : plan.movements) {

            batches.get(movement.getBatchId())
                    .deduct(
                            movement.getQuantityChange().negate()
                    );
        }

        postedOrders.add(
                plan.order.getOrderId()
        );

        posted.put(
                plan.saleId,
                plan.movements
        );

        postedSaleOrders.put(
                plan.saleId,
                plan.order
        );

        revision++;
    }

    // ================= SALE MOVEMENT HISTORY =================

    public synchronized List<StockMovement> getSaleMovements(
            int saleId) {

        return posted.getOrDefault(
                saleId,
                List.of()
        );
    }

    // ================= FIND ORIGINAL ORDER =================

    private Order findPostedOrder(Sale sale) {

        if (sale == null) {

            throw new IllegalArgumentException(
                    "Original sale is required"
            );
        }

        Order order = postedSaleOrders.get(
                sale.getTransactionId()
        );

        if (order == null
                || order.getOrderId() != sale.getOrderId()
                || order.getCashierId() != sale.getEmployeeId()) {

            throw new IllegalStateException(
                    "Original sale was not posted by this inventory"
            );
        }

        return order;
    }

    // ================= RETURN MOVEMENT HISTORY =================

    public synchronized List<StockMovement> getReturnMovements(
            int returnId) {

        return postedReturns.getOrDefault(
                returnId,
                List.of()
        );
    }

    public synchronized List<StockMovement> getRestorationHistory(
            int saleId) {

        return restoredBySale.getOrDefault(
                saleId,
                List.of()
        );
    }

    // ================= VALIDATE RESTORATION =================

    private void validateRestoration(
            List<ReturnStockPlanner.Allocation> allocations,
            LocalDate date) {

        Map<String, BigDecimal> batchTotals =
                new LinkedHashMap<>();

        for (ReturnStockPlanner.Allocation allocation :
                allocations) {

            StockBatch batch =
                    batches.get(allocation.getBatchId());

            if (batch == null) {

                throw new IllegalStateException(
                        "Original stock batch no longer exists"
                );
            }

            if (batch.isExpired(date)) {

                throw new IllegalStateException(
                        "Cannot restore into an expired batch"
                );
            }

            if (batch.getUnitCost().compareTo(
                    allocation.getUnitCost()
            ) != 0) {

                throw new IllegalStateException(
                        "Original batch cost does not match"
                );
            }

            batchTotals.put(allocation.getBatchId(),
                    batchTotals.getOrDefault(allocation.getBatchId(), BigDecimal.ZERO).add(allocation.getQuantity()));
        }

        for (Map.Entry<String, BigDecimal> entry : batchTotals.entrySet()) {

            StockBatch batch =
                    batches.get(entry.getKey());

            if (!batch.canRestore(entry.getValue())) {

                throw new IllegalStateException(
                        "Restoration exceeds original batch capacity"
                );
            }
        }
    }

    // ================= CHECK RESTOCK ELIGIBILITY =================

    public synchronized boolean canRestock(
            Sale sale,
            SaleItem item,
            BigDecimal quantity) {

        if (sale == null
                || item == null
                || !sale.getItems().contains(item)) {

            return false;
        }

        try {

            Order originalOrder =
                    findPostedOrder(sale);

            List<ReturnStockPlanner.Allocation> allocations =
                    ReturnStockPlanner.plan(
                            sale,
                            originalOrder,
                            item.getSaleLineId(),
                            quantity,
                            getSaleMovements(
                                    sale.getTransactionId()
                            ),
                            getRestorationHistory(
                                    sale.getTransactionId()
                            )
                    );

            validateRestoration(
                    allocations,
                    LocalDate.now(clock)
            );

            return true;

        } catch (IllegalArgumentException exception) {

            return false;
        } catch (IllegalStateException exception) {

            return false;
        }
    }

    // ================= RESTORE RETURNED STOCK =================

    public synchronized void restoreInventory(
            Sale sale,
            Return transaction) {

        if (sale == null || transaction == null) {

            throw new IllegalArgumentException(
                    "Original sale and return are required"
            );
        }

        int saleId = sale.getTransactionId();

        int returnId = transaction.getTransactionId();

        if (transaction.getOriginalSaleId() != saleId) {

            throw new IllegalArgumentException(
                    "Return does not belong to the original sale"
            );
        }

        if (postedReturns.containsKey(returnId)
                || posted.containsKey(returnId)) {

            throw new IllegalStateException(
                    "Transaction already posted"
            );
        }

        Order originalOrder =
                findPostedOrder(sale);

        List<StockMovement> previousRestorations =
                getRestorationHistory(saleId);

        List<ReturnStockPlanner.Allocation> allocations =
                new ArrayList<>();

        // 1. Plan all returned stock.

        for (ReturnItem item : transaction.getItems()) {

            if (!item.isRestock()) {

                continue;
            }

            allocations.addAll(
                    ReturnStockPlanner.plan(
                            sale,
                            originalOrder,
                            item.getOriginalSaleLineId(),
                            item.getReturnedQuantity(),
                            getSaleMovements(saleId),
                            previousRestorations
                    )
            );
        }

        LocalDateTime now =
                LocalDateTime.now(clock);

        // 2. Validate every allocation before changing stock.

        validateRestoration(
                allocations,
                now.toLocalDate()
        );

        List<StockMovement> movements =
                new ArrayList<>();

        // 3. Prepare the historical stock movement records.

        for (ReturnStockPlanner.Allocation allocation :
                allocations) {

            int movementId = ids.nextId(
                    IdGenerator.Category.STOCK_MOVEMENT
            );

            movements.add(
                    new StockMovement(
                            Integer.toString(movementId),
                            allocation.getBatchId(),
                            Integer.toString(returnId),
                            Integer.toString(allocation.getSaleLineId()),
                            Integer.toString(transaction.getEmployeeId()),
                            MovementType.RETURN,
                            allocation.getQuantity(),
                            allocation.getUnitCost(),
                            now,
                            "Restore stock from sale " + saleId
                    )
            );
        }

        // 4. Prepare updated restoration history.

        List<StockMovement> updatedHistory =
                new ArrayList<>(previousRestorations);

        updatedHistory.addAll(movements);

        List<StockMovement> savedMovements =
                List.copyOf(movements);

        List<StockMovement> savedHistory =
                List.copyOf(updatedHistory);

        // 5. Restore the actual stock quantities.

        for (StockMovement movement : savedMovements) {

            batches.get(movement.getBatchId())
                    .restore(
                            movement.getQuantityChange()
                    );
        }

        // 6. Record the completed restoration.

        postedReturns.put(
                returnId,
                savedMovements
        );

        restoredBySale.put(
                saleId,
                savedHistory
        );

        revision++;
    }

    // ================= PURCHASE RECEIVING =================

    /**
     * Receives every line of a purchase as a new lot plus a positive PURCHASE
     * movement. All lines are validated first, so a failure changes nothing.
     * Authorization is checked by PurchaseService (RECORD_PURCHASE).
     */
    public synchronized List<StockMovement> receivePurchase(
            Purchase purchase) {

        Objects.requireNonNull(purchase, "Purchase is required");

        LocalDateTime now = LocalDateTime.now(clock);

        if (purchase.getReceivedDate().isAfter(now.toLocalDate())) {

            throw new IllegalArgumentException(
                    "Purchase has not arrived"
            );
        }

        for (PurchaseItem line : purchase.getItems()) {

            StockItem item = find(line.getStockId());

            if (item.isPerishable()
                    && line.getExpiryDate() == null) {

                throw new IllegalArgumentException(
                        "Expiry required for " + item.getName()
                );
            }

            if (line.getExpiryDate() != null
                    && line.getExpiryDate()
                    .isBefore(purchase.getReceivedDate())) {

                throw new IllegalArgumentException(
                        "Expiry is before the received date for "
                                + item.getName()
                );
            }
        }

        List<StockBatch> newBatches = new ArrayList<>();

        List<StockMovement> movements = new ArrayList<>();

        for (PurchaseItem line : purchase.getItems()) {

            String batchId = Integer.toString(
                    ids.nextId(IdGenerator.Category.STOCK_BATCH)
            );

            newBatches.add(
                    new StockBatch(
                            batchId,
                            line.getStockId(),
                            Integer.toString(
                                    purchase.getTransactionId()
                            ),
                            line.getQuantity(),
                            line.getUnitCost(),
                            purchase.getReceivedDate(),
                            line.getExpiryDate()
                    )
            );

            movements.add(
                    new StockMovement(
                            Integer.toString(
                                    ids.nextId(
                                            IdGenerator.Category.STOCK_MOVEMENT
                                    )
                            ),
                            batchId,
                            Integer.toString(
                                    purchase.getTransactionId()
                            ),
                            null,
                            Integer.toString(
                                    purchase.getEmployeeId()
                            ),
                            MovementType.PURCHASE,
                            line.getQuantity(),
                            line.getUnitCost(),
                            now,
                            "Purchase " + purchase.getInvoiceNumber()
                    )
            );
        }

        for (StockBatch batch : newBatches) {

            batches.put(batch.getBatchId(), batch);
        }

        ledger.addAll(movements);

        revision++;

        return List.copyOf(movements);
    }

    // ================= WASTE / CORRECTION =================

    /**
     * Records waste, damage, expiry disposal or an authorized correction
     * against one lot. Stock can never go below zero or above the lot's
     * initial quantity. Expired lots may be written off.
     */
    public synchronized StockAdjustment recordAdjustment(
            Employee actor,
            String stockId,
            String batchId,
            BigDecimal quantityChange,
            String reason,
            MovementType type) {

        requireManager(actor);

        int employeeId = Integer.parseInt(
                actor.getEmployeeId()
        );

        find(stockId);

        StockBatch batch = batches.get(batchId);

        if (batch == null || !batch.getStockId().equals(stockId)) {

            throw new IllegalArgumentException(
                    "Unknown lot for this stock item: " + batchId
            );
        }

        if (reason == null || reason.isBlank()) {

            throw new IllegalArgumentException(
                    "A reason is required"
            );
        }

        if (quantityChange == null
                || quantityChange.signum() == 0) {

            throw new IllegalArgumentException(
                    "Quantity change must be non-zero"
            );
        }

        if (type != MovementType.WASTE
                && type != MovementType.ADJUSTMENT) {

            throw new IllegalArgumentException(
                    "Type must be WASTE or ADJUSTMENT"
            );
        }

        if (type == MovementType.WASTE
                && quantityChange.signum() > 0) {

            throw new IllegalArgumentException(
                    "Waste must reduce stock"
            );
        }

        if (quantityChange.signum() < 0) {

            batch.deduct(quantityChange.negate());

        } else if (batch.canRestore(quantityChange)) {

            batch.restore(quantityChange);

        } else {

            throw new IllegalArgumentException(
                    "Correction would exceed the lot's initial quantity"
            );
        }

        LocalDateTime now = LocalDateTime.now(clock);

        int transactionId = ids.nextId(
                IdGenerator.Category.TRANSACTION
        );

        BigDecimal cost = quantityChange.abs()
                .multiply(batch.getUnitCost());

        ledger.add(
                new StockMovement(
                        Integer.toString(
                                ids.nextId(
                                        IdGenerator.Category.STOCK_MOVEMENT
                                )
                        ),
                        batchId,
                        Integer.toString(transactionId),
                        null,
                        actor.getEmployeeId(),
                        type,
                        quantityChange,
                        batch.getUnitCost(),
                        now,
                        reason.trim()
                )
        );

        revision++;

        return new StockAdjustment(
                transactionId,
                employeeId,
                now,
                stockId,
                batchId,
                quantityChange,
                reason,
                type,
                cost
        );
    }

    /** Purchase, waste and correction movements recorded here (read-only copy). */
    public synchronized List<StockMovement> getLedger() {

        return List.copyOf(ledger);
    }

    // ================= REORDER QUANTITY =================

    public synchronized BigDecimal suggestReorderQuantity(
            String stockId) {

        return find(stockId)
                .getTargetLevel()
                .subtract(getAvailableQuantity(stockId))
                .max(BigDecimal.ZERO);
    }

    // ================= LOW STOCK ALERTS =================

    public synchronized List<InventoryAlert> getLowStockAlerts() {

        List<InventoryAlert> alerts =
                new ArrayList<>();

        for (StockItem item : items.values()) {

            String id = item.getStockId();

            if (getAvailableQuantity(id)
                    .compareTo(item.getReorderLevel()) <= 0) {

                alerts.add(
                        new InventoryAlert(
                                "low-" + id,
                                id,
                                null,
                                InventoryAlert.LOW_STOCK,
                                "Low stock: " + item.getName(),
                                LocalDateTime.now(clock)
                        )
                );
            }
        }

        return List.copyOf(alerts);
    }

    // ================= EXPIRY ALERTS =================

    public synchronized List<InventoryAlert> getExpiryAlerts() {

        return getExpiryAlerts(7);
    }

    public synchronized List<InventoryAlert> getExpiryAlerts(
            int days) {

        if (days < 0) {

            throw new IllegalArgumentException(
                    "Negative expiry window"
            );
        }

        LocalDate today =
                LocalDate.now(clock);

        List<InventoryAlert> alerts =
                new ArrayList<>();

        for (StockBatch batch : batches.values()) {

            LocalDate expiry =
                    batch.getExpiryDate();

            if (expiry == null
                    || expiry.isAfter(today.plusDays(days))
                    || batch.getRemainingQuantity().signum() == 0) {

                continue;
            }

            String type = batch.isExpired(today)
                    ? InventoryAlert.EXPIRED
                    : InventoryAlert.EXPIRING_SOON;

            alerts.add(
                    new InventoryAlert(
                            type + "-" + batch.getBatchId(),
                            batch.getStockId(),
                            batch.getBatchId(),
                            type,
                            find(batch.getStockId()).getName() + " lot " + batch.getBatchId() + ": "
                                    + batch.getRemainingQuantity().stripTrailingZeros().toPlainString()
                                    + (batch.isExpired(today) ? " expired on " : " expires on ") + expiry,
                            LocalDateTime.now(clock)
                    )
            );
        }

        return List.copyOf(alerts);
    }
}