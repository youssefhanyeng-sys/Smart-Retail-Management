package transaction.returns;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ReturnRequest {

    // ================= REQUESTED ITEM =================

    public static class RequestedItem {
        private final int originalSaleLineId;
        private final BigDecimal quantity;
        private final boolean restock;

        public RequestedItem(int originalSaleLineId, BigDecimal quantity, boolean restock) {
            if (originalSaleLineId <= 0) {

                throw new IllegalArgumentException(
                        "Invalid original sale line ID");
            }

            if (quantity == null ||
                    quantity.signum() <= 0) {

                throw new IllegalArgumentException(
                        "Returned quantity must be positive");
            }
            this.originalSaleLineId = originalSaleLineId;
            this.quantity = quantity;
            this.restock = restock;
        }

        public int getOriginalSaleLineId() {
            return originalSaleLineId;
        }

        public BigDecimal getQuantity() {
            return quantity;
        }

        public boolean isRestock() {
            return restock;
        }
    }

    // ================= ATTRIBUTES =================

    private final int requestId;

    private final int originalSaleId;

    private final String reason;

    private final List<RequestedItem> items;

    // ================= CONSTRUCTOR =================

    public ReturnRequest(
            int requestId,
            int originalSaleId,
            String reason,
            List<RequestedItem> items) {

        // Validate request ID

        if (requestId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid return request ID");
        }

        // Validate original sale ID

        if (originalSaleId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid original sale ID");
        }

        // Validate return reason

        if (reason == null || reason.isBlank()) {

            throw new IllegalArgumentException(
                    "Return reason is required");
        }

        // Validate requested items

        if (items == null || items.isEmpty()) {

            throw new IllegalArgumentException(
                    "Return request must contain items");
        }

        // Prevent duplicate sale lines

        Set<Integer> lineIds = new HashSet<>();

        for (RequestedItem item : items) {

            if (item == null) {

                throw new IllegalArgumentException(
                        "Return item cannot be null");
            }

            if (!lineIds.add(
                    item.getOriginalSaleLineId())) {

                throw new IllegalArgumentException(
                        "Duplicate original sale line");
            }
        }

        // Store validated information

        this.requestId = requestId;

        this.originalSaleId = originalSaleId;

        this.reason = reason.strip();

        this.items = List.copyOf(items);
    }

    // ================= GETTERS =================

    public int getRequestId() {

        return requestId;
    }

    public int getOriginalSaleId() {

        return originalSaleId;
    }

    public String getReason() {

        return reason;
    }

    public List<RequestedItem> getItems() {

        return items;
    }

    // ================= HELPER METHODS =================

    public int getItemCount() {

        return items.size();
    }

    public boolean requiresRestocking() {

        for (RequestedItem item : items) {

            if (item.isRestock()) {

                return true;
            }
        }

        return false;
    }
}
