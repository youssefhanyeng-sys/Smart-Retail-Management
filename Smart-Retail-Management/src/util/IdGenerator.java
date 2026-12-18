package util;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

public final class IdGenerator {

    public enum Category {
        CUSTOMER,
        EMPLOYEE,
        SUPPLIER,
        PRODUCT,
        STOCK_BATCH,
        STOCK_MOVEMENT,
        TABLE,
        TABLE_SESSION,
        ORDER,
        TRANSACTION,
        TRANSACTION_LINE,
        RECEIPT,
        KITCHEN_TICKET,
        SHIFT,
        LOYALTY_MOVEMENT,
        AUDIT_LOG
    }

    private final EnumMap<Category, Integer> lastIssued =
            new EnumMap<>(Category.class);

    public IdGenerator() {
        this(Map.of());
    }

    public IdGenerator(Map<Category, Integer> savedCounters) {
        Objects.requireNonNull(savedCounters, "Saved counters are required");

        for (Map.Entry<Category, Integer> entry : savedCounters.entrySet()) {
            Category category = Objects.requireNonNull(entry.getKey(), "ID category is required");
            Integer id = entry.getValue();

            if (id == null || id < 0) {
                throw new IllegalArgumentException("Invalid saved counter for " + category);
            }

            lastIssued.put(category, id);
        }
    }

    public synchronized int nextId(Category category) {
        Objects.requireNonNull(category, "ID category is required");

        int previousId = lastIssued.getOrDefault(category, 0);
        int nextId = Math.incrementExact(previousId);

        lastIssued.put(category, nextId);
        return nextId;
    }

    public synchronized void reserveId(Category category, int id) {
        Objects.requireNonNull(category, "ID category is required");
        if (id <= 0) {
            throw new IllegalArgumentException("Invalid ID");
        }
        if (id > lastIssued.getOrDefault(category, 0)) {
            lastIssued.put(category, id);
        }
    }

    public synchronized Map<Category, Integer> snapshot() {
        return Map.copyOf(lastIssued);
    }
}
