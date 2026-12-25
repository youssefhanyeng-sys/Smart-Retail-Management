package store;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The basket at a till. It keeps only product, size and option IDs, so the
 * store prices every line again from the saved menu at checkout.
 */
public final class Cart {
    public static class Line {
        private final String productId;
        private final String variantId;
        private final Map<String, Integer> options;
        private final int quantity;
        private final String notes;

        public Line(String productId, String variantId, Map<String, Integer> options, int quantity,
                String notes) {
            if (productId == null || productId.isBlank()) throw new IllegalArgumentException("Choose a product.");
            if (quantity <= 0) throw new IllegalArgumentException("Quantity must be at least 1.");
            notes = notes == null ? "" : notes.strip();
            this.productId = productId;
            this.variantId = variantId;
            this.options = Map.copyOf(options == null ? Map.of() : new LinkedHashMap<>(options));
            this.quantity = quantity;
            this.notes = notes;
        }

        public String getProductId() {
            return productId;
        }

        public String getVariantId() {
            return variantId;
        }

        public Map<String, Integer> getOptions() {
            return options;
        }

        public int getQuantity() {
            return quantity;
        }

        public String getNotes() {
            return notes;
        }

        public Line withQuantity(int quantity) {
            return new Line(productId, variantId, options, quantity, notes);
        }
    }

    private final List<Line> lines = new ArrayList<>();
    private String pickupName = "";
    private order.OrderType orderType = order.OrderType.TAKEAWAY;
    private int tableNumber;
    private int customerId;
    private int discountPolicyId;
    private int pointsToRedeem;

    public void add(Line line) {
        lines.add(java.util.Objects.requireNonNull(line));
    }

    public void remove(int index) {
        lines.remove(index);
    }

    public void setQuantity(int index, int quantity) {
        if (quantity <= 0) {
            lines.remove(index);
        } else {
            lines.set(index, lines.get(index).withQuantity(quantity));
        }
    }

    public List<Line> lines() { return List.copyOf(lines); }

    public boolean isEmpty() { return lines.isEmpty(); }

    public String getPickupName() { return pickupName; }

    public void setPickupName(String name) {
        pickupName = name == null ? "" : name.strip();
    }

    public order.OrderType getOrderType() { return orderType; }

    /** Takeaway by default. Switching away from dine-in forgets the table. */
    public void setOrderType(order.OrderType type) {
        orderType = java.util.Objects.requireNonNull(type, "Choose an order type.");
        if (type != order.OrderType.DINE_IN) tableNumber = 0;
    }

    public int getTableNumber() { return tableNumber; }

    public void setTableNumber(int number) {
        if (number < 0) throw new IllegalArgumentException("Table numbers start at 1.");
        tableNumber = number;
    }

    /** The registered customer for loyalty points, or 0 for a walk-in guest. */
    public int getCustomerId() { return customerId; }

    /** Changing the customer forgets points chosen for the previous one. */
    public void setCustomerId(int id) {
        int next = Math.max(0, id);
        if (next != customerId) pointsToRedeem = 0;
        customerId = next;
    }

    /** The chosen discount policy, or 0 for none. */
    public int getDiscountPolicyId() { return discountPolicyId; }

    public void setDiscountPolicyId(int id) { discountPolicyId = Math.max(0, id); }

    /** Loyalty points the customer spends on this order, or 0. One discount per order. */
    public int getPointsToRedeem() { return pointsToRedeem; }

    public void setPointsToRedeem(int points) { pointsToRedeem = Math.max(0, points); }

    public void clear() {
        lines.clear();
        pickupName = "";
        orderType = order.OrderType.TAKEAWAY;
        tableNumber = 0;
        customerId = 0;
        discountPolicyId = 0;
        pointsToRedeem = 0;
    }
}
