package inventory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Pure planning logic: never mutates batches, never saves. */
public final class FefoPlanner {

    private FefoPlanner() { }

    /** One planned deduction from one lot, at that lot's historical cost. */
    public static final class Allocation {
        private final String stockId;
        private final String batchId;
        private final BigDecimal quantity;   // positive amount to take
        private final BigDecimal unitCost;

        Allocation(String stockId, String batchId, BigDecimal quantity, BigDecimal unitCost) {
            this.stockId = stockId;
            this.batchId = batchId;
            this.quantity = quantity;
            this.unitCost = unitCost;
        }

        public String getStockId() { return stockId; }
        public String getBatchId() { return batchId; }
        public BigDecimal getQuantity() { return quantity; }
        public BigDecimal getUnitCost() { return unitCost; }
        public BigDecimal getTotalCost() { return quantity.multiply(unitCost); }
    }

    /** Earliest expiry first; lots without expiry last, oldest received first (FIFO). */
    private static final Comparator<StockBatch> FEFO_ORDER =
            new Comparator<StockBatch>() {
                @Override
                public int compare(StockBatch first, StockBatch second) {
                    LocalDate firstExpiry = first.getExpiryDate();
                    LocalDate secondExpiry = second.getExpiryDate();
                    int result = 0;
                    if (firstExpiry == null && secondExpiry != null) {
                        result = 1;
                    } else if (firstExpiry != null && secondExpiry == null) {
                        result = -1;
                    } else if (firstExpiry != null) {
                        result = firstExpiry.compareTo(secondExpiry);
                    }
                    if (result == 0) {
                        result = first.getReceivedDate().compareTo(second.getReceivedDate());
                    }
                    if (result == 0) {
                        result = first.getBatchId().compareTo(second.getBatchId());
                    }
                    return result;
                }
            };

    private static List<StockBatch> usableBatches(String stockId,
                                                  Collection<StockBatch> batches,
                                                  LocalDate today) {
        List<StockBatch> usable = new ArrayList<>();
        for (StockBatch b : batches) {
            if (b.getStockId().equals(stockId)
                    && !b.isExpired(today)
                    && !b.getReceivedDate().isAfter(today)
                    && b.getRemainingQuantity().signum() > 0) {
                usable.add(b);
            }
        }
        usable.sort(FEFO_ORDER);
        return usable;
    }

    /** Sum of unexpired remaining quantity. */
    public static BigDecimal availableQuantity(String stockId,
                                               Collection<StockBatch> batches,
                                               LocalDate today) {
        BigDecimal total = BigDecimal.ZERO;
        for (StockBatch b : usableBatches(stockId, batches, today)) {
            total = total.add(b.getRemainingQuantity());
        }
        return total;
    }

    /**
     * Allocates the whole demand or nothing: if any item is short, throws
     * IllegalStateException listing every shortage, and nothing has changed.
     */
    public static List<Allocation> plan(Map<String, BigDecimal> demand,
                                        Collection<StockBatch> batches,
                                        LocalDate today) {
        List<Allocation> result = new ArrayList<>();
        List<String> shortages = new ArrayList<>();

        for (Map.Entry<String, BigDecimal> entry : demand.entrySet()) {
            String stockId = entry.getKey();
            BigDecimal needed = entry.getValue();
            if (needed.signum() <= 0) continue;

            BigDecimal left = needed;
            List<Allocation> part = new ArrayList<>();
            for (StockBatch b : usableBatches(stockId, batches, today)) {
                if (left.signum() == 0) break;
                BigDecimal take = b.getRemainingQuantity().min(left);
                part.add(new Allocation(stockId, b.getBatchId(), take, b.getUnitCost()));
                left = left.subtract(take);
            }
            if (left.signum() > 0) {
                shortages.add(stockId + " (need " + needed.toPlainString()
                        + ", usable " + needed.subtract(left).toPlainString() + ")");
            } else {
                result.addAll(part);
            }
        }
        if (!shortages.isEmpty()) {
            throw new IllegalStateException("Insufficient stock: " + String.join("; ", shortages));
        }
        return Collections.unmodifiableList(result);
    }
}