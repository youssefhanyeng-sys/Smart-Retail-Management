package inventory;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import order.Order;
import order.OrderStatus;
import order.OrderItem;
import product.*;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.function.BiPredicate;

/** One in-memory inventory. Use a separate instance per candidate state. */
public final class InventoryManager {
    private final Map<String, StockItem> items = new LinkedHashMap<>();
    private final Map<String, StockBatch> batches = new LinkedHashMap<>();
    private final Map<Integer, List<StockMovement>> posted = new LinkedHashMap<>();
    private final Clock clock;
    private final IdGenerator ids;
    private final BiPredicate<Employee, Permission> allowed;
    private long revision;
    private final Set<Integer> postedOrders = new HashSet<>();

    public InventoryManager(Clock clock, IdGenerator ids, BiPredicate<Employee, Permission> allowed) {
        this.clock = Objects.requireNonNull(clock);
        this.ids = Objects.requireNonNull(ids);
        this.allowed = Objects.requireNonNull(allowed);
    }

    private void requireManager(Employee actor) {
        if (actor == null || !allowed.test(actor, Permission.MANAGE_INVENTORY)) {
            throw new SecurityException("Inventory permission required");
        }
    }

    public void addStockItem(Employee actor, StockItem item) {
        requireManager(actor);
        if (items.putIfAbsent(item.getStockId(), item) != null) {
            throw new IllegalArgumentException("Duplicate stock ID");
        }
        revision++;
    }

    private StockItem find(String id) {
        StockItem item = items.get(id);
        if (item == null) throw new IllegalArgumentException("Unknown stock: " + id);
        return item;
    }

    public void updateStockItem(Employee actor, StockItem item) {
        requireManager(actor);
        StockItem old = find(item.getStockId());
        if (old.getBaseUnit() != item.getBaseUnit() || old.isPerishable() != item.isPerishable()) {
            throw new IllegalArgumentException("Stock units and perishability must remain stable");
        }
        items.put(item.getStockId(), item);
        revision++;
    }

    private static StockBatch copy(StockBatch b) {
        StockBatch result = new StockBatch(b.getBatchId(), b.getStockId(), b.getPurchaseId(),
                b.getInitialQuantity(), b.getUnitCost(), b.getReceivedDate(), b.getExpiryDate());
        BigDecimal used = b.getInitialQuantity().subtract(b.getRemainingQuantity());
        if (used.signum() > 0) result.deduct(used);
        return result;
    }

    // Load an existing lot. Purchase posting will belong to the persistence integration.
    public void addBatch(Employee actor, StockBatch batch) {
        requireManager(actor);
        StockItem item = find(batch.getStockId());
        if (item.isPerishable() && batch.getExpiryDate() == null) {
            throw new IllegalArgumentException("Expiry required");
        }
        if (batch.getReceivedDate().isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("Batch has not arrived");
        }
        if (batches.putIfAbsent(batch.getBatchId(), copy(batch)) != null) {
            throw new IllegalArgumentException("Duplicate batch ID");
        }
        revision++;
    }

    public BigDecimal getAvailableQuantity(String stockId) {
        find(stockId);
        return FefoPlanner.availableQuantity(stockId, batches.values(), LocalDate.now(clock));
    }

    private boolean enough(Map<String, BigDecimal> demand) {
        for (var entry : demand.entrySet()) {
            if (!items.containsKey(entry.getKey())
                    || getAvailableQuantity(entry.getKey()).compareTo(entry.getValue()) < 0) {
                return false;
            }
        }
        return true;
    }

    public boolean canSell(Product product) {
        if (!product.isSellable() || product instanceof MenuItem) return false;
        StockItem item = items.get(product.getStockId());
        if (item == null) return false;
        // A weighted product may be sold in increments of 0.001 selling units.
        if (product instanceof WeightedProduct weighted) {
            return item.getBaseUnit() == MeasurementUnit.GRAM
                    && getAvailableQuantity(item.getStockId())
                    .compareTo(weighted.toBaseQuantity(new BigDecimal("0.001"))) >= 0;
        }
        return item.getBaseUnit() == MeasurementUnit.PIECE
                && getAvailableQuantity(item.getStockId()).compareTo(BigDecimal.ONE) >= 0;
    }

    public boolean canPrepare(MenuItem drink, DrinkVariant variant) {
        if (!drink.isSellable() || variant == null || !variant.isAvailable()
                || drink.findVariant(variant.getVariantId()) != variant) return false;
        return trySelection(drink, variant, new HashMap<>(), 0, 0, 0);
    }

    // Try valid selections until one fits, including options that remove ingredients.
    private boolean trySelection(MenuItem drink, DrinkVariant variant, Map<String, Integer> choice,
                                 int groupIndex, int optionIndex, int count) {
        List<OptionGroup> groups = drink.getOptionGroups();
        if (groupIndex == groups.size()) {
            StockDemand demand = new StockDemand();
            try {
                demand.addMenuItem(drink, variant.getVariantId(), choice, BigDecimal.ONE);
            } catch (IllegalArgumentException invalidCombination) {
                return false;
            }
            return enough(demand.asMap());
        }
        OptionGroup group = groups.get(groupIndex);
        if (optionIndex == group.getOptions().size()) {
            return count >= group.getMinSelections()
                    && trySelection(drink, variant, choice, groupIndex + 1, 0, 0);
        }
        DrinkOption option = group.getOptions().get(optionIndex);
        int limit = option.isAvailable()
                ? Math.min(option.getMaxSelection(), group.getMaxSelections() - count) : 0;
        for (int n = 0; n <= limit; n++) {
            if (n > 0) choice.put(option.getOptionId(), n);
            boolean works = trySelection(drink, variant, choice, groupIndex, optionIndex + 1, count + n);
            choice.remove(option.getOptionId());
            if (works) return true;
        }
        return false;
    }

    private Map<String, BigDecimal> requirements(OrderItem line) {
        Product product = line.getProduct();
        if (!(product instanceof MenuItem)) {
            MeasurementUnit unit = product instanceof WeightedProduct
                    ? MeasurementUnit.GRAM : MeasurementUnit.PIECE;
            if (find(product.getStockId()).getBaseUnit() != unit) {
                throw new IllegalArgumentException("Incorrect retail stock unit");
            }
        }
        StockDemand demand = new StockDemand();
        for (RecipeItem ingredient : line.getRecipeRequirements()) {
            find(ingredient.getStockId());
            demand.add(ingredient.getStockId(), ingredient.getRequiredQuantity());
        }
        return demand.asMap();
    }

    public boolean canFulfill(Order order) {
        List<OrderItem> lines = order.getItems();
        if (lines.isEmpty()) return false;
        Map<String, BigDecimal> total = new LinkedHashMap<>();
        try {
            for (OrderItem line : lines) {
                requirements(line).forEach((key, qty) -> total.merge(key, qty, BigDecimal::add));
            }
        } catch (IllegalArgumentException | IllegalStateException invalidLine) {
            return false;
        }
        return enough(total);
    }

    // Only this manager can construct plans. Callers can inspect the costs before posting.
    public final class ConsumptionPlan {
        private final InventoryManager owner = InventoryManager.this;
        private final long version = revision;
        private final Order order;
        private final Map<Integer, Map<String, BigDecimal>> demand;
        private final int saleId;
        private final LocalDate date;
        private final List<StockMovement> movements;

        private ConsumptionPlan(Order order, Map<Integer, Map<String, BigDecimal>> demand,
                                int saleId, LocalDate date, List<StockMovement> movements) {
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

    public ConsumptionPlan planConsumption(Order order, int saleId, int actorId) {
        if (saleId <= 0 || actorId <= 0 || order.getCashierId() != actorId) {
            throw new IllegalArgumentException("Invalid sale or cashier");
        }
        if (postedOrders.contains(order.getOrderId())
                || (order.getStatus() != OrderStatus.DRAFT && order.getStatus() != OrderStatus.PAID)) {
            throw new IllegalStateException("Order cannot be posted");
        }
        if (posted.containsKey(saleId)) throw new IllegalStateException("Sale already posted");
        List<OrderItem> lines = order.getItems();
        if (lines.isEmpty()) throw new IllegalArgumentException("Empty order");
        LocalDateTime now = LocalDateTime.now(clock);
        Map<String, StockBatch> working = new LinkedHashMap<>();
        batches.forEach((id, batch) -> working.put(id, copy(batch)));
        Map<Integer, Map<String, BigDecimal>> demand = new LinkedHashMap<>();
        List<StockMovement> movements = new ArrayList<>();
        for (OrderItem line : lines) {
            demand.put(line.getLineId(), requirements(line));
            var allocations = FefoPlanner.plan(demand.get(line.getLineId()), working.values(), now.toLocalDate());
            for (var allocation : allocations) {
                // Later lines can use only what remains in this temporary copy.
                working.get(allocation.getBatchId()).deduct(allocation.getQuantity());
                int movementId = ids.nextId(IdGenerator.Category.STOCK_MOVEMENT);
                movements.add(new StockMovement(Integer.toString(movementId), allocation.getBatchId(),
                        Integer.toString(saleId), Integer.toString(line.getLineId()),
                        Integer.toString(actorId), MovementType.SALE, allocation.getQuantity().negate(),
                        allocation.getUnitCost(), now, "Sale consumption"));
            }
        }
        return new ConsumptionPlan(order, demand, saleId, now.toLocalDate(), movements);
    }

    // Internal candidate-state step only. The checkout service must validate payment first.
    public void applyMovements(ConsumptionPlan plan) {
        if (plan.owner != this || plan.version != revision || posted.containsKey(plan.saleId)
                || !plan.date.equals(LocalDate.now(clock))) {
            throw new IllegalStateException("Stale, foreign or already applied plan");
        }
        List<OrderItem> lines = plan.order.getItems();
        if (plan.order.getStatus() != OrderStatus.PAID || lines.size() != plan.demand.size()) {
            throw new IllegalStateException("An unchanged paid order is required");
        }
        for (OrderItem line : lines) {
            if (!requirements(line).equals(plan.demand.get(line.getLineId()))) {
                throw new IllegalStateException("Order demand changed after planning");
            }
        }
        for (StockMovement movement : plan.movements) {
            batches.get(movement.getBatchId()).deduct(movement.getQuantityChange().negate());
        }
        postedOrders.add(plan.order.getOrderId());
        posted.put(plan.saleId, plan.movements);
        revision++;
    }

    public List<StockMovement> getSaleMovements(int saleId) {
        return posted.getOrDefault(saleId, List.of());
    }

    public BigDecimal suggestReorderQuantity(String stockId) {
        return find(stockId).getTargetLevel().subtract(getAvailableQuantity(stockId)).max(BigDecimal.ZERO);
    }

    public List<InventoryAlert> getLowStockAlerts() {
        List<InventoryAlert> alerts = new ArrayList<>();
        for (StockItem item : items.values()) {
            String id = item.getStockId();
            if (getAvailableQuantity(id).compareTo(item.getReorderLevel()) <= 0) {
                alerts.add(new InventoryAlert("low-" + id, id, null, InventoryAlert.LOW_STOCK,
                        "Low stock: " + item.getName(), LocalDateTime.now(clock)));
            }
        }
        return List.copyOf(alerts);
    }

    public List<InventoryAlert> getExpiryAlerts() {
        return getExpiryAlerts(7);
    }

    public List<InventoryAlert> getExpiryAlerts(int days) {
        if (days < 0) throw new IllegalArgumentException("Negative expiry window");
        LocalDate today = LocalDate.now(clock);
        List<InventoryAlert> alerts = new ArrayList<>();
        for (StockBatch batch : batches.values()) {
            LocalDate expiry = batch.getExpiryDate();
            if (expiry == null || expiry.isAfter(today.plusDays(days))
                    || batch.getRemainingQuantity().signum() == 0) continue;
            String type = batch.isExpired(today) ? InventoryAlert.EXPIRED : InventoryAlert.EXPIRING_SOON;
            alerts.add(new InventoryAlert(type + "-" + batch.getBatchId(), batch.getStockId(),
                    batch.getBatchId(), type, "Expiry date: " + expiry, LocalDateTime.now(clock)));
        }
        return List.copyOf(alerts);
    }
}
