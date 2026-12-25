package inventory;

import order.Order;
import order.OrderItem;
import product.MenuItem;
import product.UnitProduct;
import product.WeightedProduct;
import transaction.sale.Sale;
import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.util.*;

public final class ReturnStockPlanner {

    private ReturnStockPlanner() {
    }

    // ================= RESTORATION ALLOCATION =================

    public static class Allocation {
        private final int saleLineId;
        private final String batchId;
        private final BigDecimal quantity;
        private final BigDecimal unitCost;

        public Allocation(int saleLineId, String batchId, BigDecimal quantity, BigDecimal unitCost) {
            this.saleLineId = saleLineId;
            this.batchId = batchId;
            this.quantity = quantity;
            this.unitCost = unitCost;
        }

        public int getSaleLineId() {
            return saleLineId;
        }

        public String getBatchId() {
            return batchId;
        }

        public BigDecimal getQuantity() {
            return quantity;
        }

        public BigDecimal getUnitCost() {
            return unitCost;
        }

        public BigDecimal getTotalCost() {

            return quantity.multiply(unitCost);
        }
    }

    // ================= PLAN STOCK RESTORATION =================

    public static List<Allocation> plan(
            Sale sale,
            Order originalOrder,
            int saleLineId,
            BigDecimal returnedQuantity,
            List<StockMovement> originalMovements,
            List<StockMovement> previousRestorations) {

        // 1. Validate the original sale and order.

        if (sale == null || originalOrder == null) {

            throw new IllegalArgumentException(
                    "Original sale and order are required"
            );
        }

        if (sale.getOrderId() != originalOrder.getOrderId()) {

            throw new IllegalArgumentException(
                    "Order does not belong to the original sale"
            );
        }

        if (saleLineId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid sale line ID"
            );
        }

        if (returnedQuantity == null
                || returnedQuantity.signum() <= 0) {

            throw new IllegalArgumentException(
                    "Returned quantity must be positive"
            );
        }

        if (originalMovements == null
                || previousRestorations == null) {

            throw new IllegalArgumentException(
                    "Stock movement history is required"
            );
        }

        // 2. Find the original sale line.

        SaleItem saleItem = null;
        for (SaleItem item : sale.getItems()) {
            if (item.getSaleLineId() == saleLineId) {
                saleItem = item;
                break;
            }
        }
        if (saleItem == null) {
            throw new IllegalArgumentException(
                                "Original sale line not found"
                        );
        }

        // 3. Find the corresponding order line.

        OrderItem orderItem = null;
        for (OrderItem item : originalOrder.getItems()) {
            if (item.getLineId() == saleLineId) {
                orderItem = item;
                break;
            }
        }
        if (orderItem == null) {
            throw new IllegalArgumentException(
                                "Original order line not found"
                        );
        }

        if (saleItem.getQuantity()
                .compareTo(orderItem.getQuantity()) != 0) {

            throw new IllegalStateException(
                    "Sale and order quantities do not match"
            );
        }

        if (returnedQuantity.compareTo(
                saleItem.getQuantity()) > 0) {

            throw new IllegalArgumentException(
                    "Returned quantity exceeds sold quantity"
            );
        }

        // 4. Only retail products can be restored.
        // MenuItem extends UnitProduct, so it must be
        // explicitly excluded.

        if (orderItem.getProduct() instanceof MenuItem
                || (!(orderItem.getProduct()
                instanceof UnitProduct)
                && !(orderItem.getProduct()
                instanceof WeightedProduct))) {

            throw new IllegalArgumentException(
                    "Prepared drinks cannot be restocked"
            );
        }

        if (!orderItem.getProduct()
                .validateQuantity(returnedQuantity)) {

            throw new IllegalArgumentException(
                    "Invalid returned product quantity"
            );
        }

        // 5. Convert selling quantity to inventory quantity.

        BigDecimal requiredQuantity =
                returnedQuantity;

        BigDecimal originalStockQuantity =
                saleItem.getQuantity();

        if (orderItem.getProduct() instanceof WeightedProduct) {
            WeightedProduct weighted = (WeightedProduct) orderItem.getProduct();

            requiredQuantity =
                    weighted.toBaseQuantity(returnedQuantity);

            originalStockQuantity =
                    weighted.toBaseQuantity(
                            saleItem.getQuantity()
                    );
        }

        String saleId =
                Integer.toString(sale.getTransactionId());

        String lineId =
                Integer.toString(saleLineId);

        // 6. Collect the original stock consumption.

        Map<String, BigDecimal> consumed =
                new LinkedHashMap<>();

        Map<String, BigDecimal> historicalCosts =
                new LinkedHashMap<>();

        Set<String> movementIds =
                new HashSet<>();

        for (StockMovement movement : originalMovements) {

            if (movement == null) {

                throw new IllegalArgumentException(
                        "Invalid original stock movement"
                );
            }

            if (!lineId.equals(movement.getSaleLineId())) {

                continue;
            }

            if (!saleId.equals(movement.getTransactionId())
                    || movement.getType() != MovementType.SALE
                    || movement.getQuantityChange()
                    .signum() >= 0) {

                throw new IllegalStateException(
                        "Invalid original sale movement"
                );
            }

            if (!movementIds.add(
                    movement.getMovementId())) {

                throw new IllegalStateException(
                        "Duplicate stock movement"
                );
            }

            String batchId = movement.getBatchId();

            BigDecimal unitCost =
                    movement.getRecordedUnitCost();

            BigDecimal previousCost =
                    historicalCosts.putIfAbsent(
                            batchId,
                            unitCost
                    );

            if (previousCost != null
                    && previousCost.compareTo(unitCost) != 0) {

                throw new IllegalStateException(
                        "Inconsistent historical batch cost"
                );
            }

            consumed.put(batchId,
                    consumed.getOrDefault(batchId, BigDecimal.ZERO).add(movement.getQuantityChange().abs()));
        }

        // 7. Reconcile recorded consumption.

        BigDecimal totalConsumed = BigDecimal.ZERO;
        for (BigDecimal quantity : consumed.values()) {
            totalConsumed = totalConsumed.add(quantity);
        }

        if (totalConsumed.compareTo(
                originalStockQuantity) != 0) {

            throw new IllegalStateException(
                    "Original stock consumption does not match sale"
            );
        }

        // 8. Calculate remaining restorable quantities.

        Map<String, BigDecimal> remaining =
                new LinkedHashMap<>(consumed);

        for (StockMovement movement : previousRestorations) {

            if (movement == null) {

                throw new IllegalArgumentException(
                        "Invalid historical return movement"
                );
            }

            if (!lineId.equals(movement.getSaleLineId())) {

                continue;
            }

            if (movement.getType() != MovementType.RETURN
                    || movement.getQuantityChange()
                    .signum() <= 0) {

                throw new IllegalStateException(
                        "Invalid historical restoration"
                );
            }

            if (!movementIds.add(
                    movement.getMovementId())) {

                throw new IllegalStateException(
                        "Duplicate historical movement"
                );
            }

            String batchId = movement.getBatchId();

            if (!remaining.containsKey(batchId)) {

                throw new IllegalStateException(
                        "Restoration references an unknown batch"
                );
            }

            if (historicalCosts.get(batchId)
                    .compareTo(
                            movement.getRecordedUnitCost()
                    ) != 0) {

                throw new IllegalStateException(
                        "Historical restoration cost mismatch"
                );
            }

            BigDecimal available = remaining.get(batchId)
                    .subtract(
                            movement.getQuantityChange()
                    );

            if (available.signum() < 0) {

                throw new IllegalStateException(
                        "Historical restoration exceeds consumption"
                );
            }

            remaining.put(batchId, available);
        }

        // 9. Allocate the new restoration.

        List<Allocation> allocations =
                new ArrayList<>();

        BigDecimal quantityLeft = requiredQuantity;

        for (Map.Entry<String, BigDecimal> entry
                : remaining.entrySet()) {

            if (quantityLeft.signum() == 0) {

                break;
            }

            String batchId = entry.getKey();

            BigDecimal available = entry.getValue();

            if (available.signum() == 0) {

                continue;
            }

            BigDecimal restoreQuantity =
                    quantityLeft.min(available);

            allocations.add(
                    new Allocation(
                            saleLineId,
                            batchId,
                            restoreQuantity,
                            historicalCosts.get(batchId)
                    )
            );

            quantityLeft =
                    quantityLeft.subtract(restoreQuantity);
        }

        // 10. Reject excessive restoration.

        if (quantityLeft.signum() > 0) {

            throw new IllegalArgumentException(
                    "Returned quantity exceeds restorable stock"
            );
        }

        return List.copyOf(allocations);
    }
}