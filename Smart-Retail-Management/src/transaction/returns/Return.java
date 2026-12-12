package transaction.returns;

import transaction.Transaction;
import payment.PaymentResult;
import payment.PaymentStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.HashSet;

public final class Return extends Transaction {

    private final String originalSaleId;
    private final String approverId;
    private final String reason;
    private final String shiftId;
    private final List<ReturnItem> items;
    private final PaymentResult refundResult;

    public Return(String transactionId,
                  String employeeId,
                  LocalDateTime timestamp,
                  String notes,
                  String originalSaleId,
                  String approverId,
                  String reason,
                  String shiftId,
                  List<ReturnItem> items,
                  PaymentResult refundResult) {

        super(transactionId, employeeId, timestamp, notes);

        if (originalSaleId == null || originalSaleId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid original sale ID");
        }

        if (approverId == null || approverId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid approver ID");
        }

        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException(
                    "Return reason is required");
        }

        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException(
                    "Return must contain at least one item");
        }

        if (refundResult == null ||
                refundResult.getStatus() != PaymentStatus.REFUNDED) {
            throw new IllegalArgumentException(
                    "Return requires a successful refund result");
        }

        this.originalSaleId = originalSaleId;
        this.approverId = approverId;
        this.reason = reason;
        this.shiftId = shiftId;
        this.items = List.copyOf(items);
        this.refundResult = refundResult;

        Set<String> lineIds = new HashSet<>();

        for (ReturnItem item : this.items) {

            if (!lineIds.add(item.getOriginalSaleLineId())) {
                throw new IllegalArgumentException(
                        "Duplicate returned sale line");
            }
        }

        if (refundResult.getRequestedAmount()
                .compareTo(getTotal()) != 0) {

            throw new IllegalArgumentException(
                    "Refund amount does not match return total");
        }
    }

    @Override
    public BigDecimal getTotal() {

        BigDecimal total = BigDecimal.ZERO;

        for (ReturnItem item : items) {
            total = total.add(item.getRefundAmount());
        }

        return total.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public String getTransactionType() {
        return "RETURN";
    }

    public String getOriginalSaleId() {
        return originalSaleId;
    }

    public String getApproverId() {
        return approverId;
    }

    public String getReason() {
        return reason;
    }

    public String getShiftId() {
        return shiftId;
    }

    public List<ReturnItem> getItems() {
        return items;
    }

    public PaymentResult getRefundResult() {
        return refundResult;
    }
}
