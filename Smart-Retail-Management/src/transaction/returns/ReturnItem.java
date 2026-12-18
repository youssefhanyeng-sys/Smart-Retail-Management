
package transaction.returns;

import java.math.BigDecimal;

public final class ReturnItem {

    private final int originalSaleLineId;
    private final BigDecimal returnedQuantity;
    private final BigDecimal refundAmount;
    private final BigDecimal reversedTax;
    private final boolean restock;

    public ReturnItem(
            int originalSaleLineId,
            BigDecimal returnedQuantity,
            BigDecimal refundAmount,
            BigDecimal reversedTax,
            boolean restock) {

        if (originalSaleLineId <= 0) {
            throw new IllegalArgumentException(
                    "Invalid original sale line ID");
        }

        if (returnedQuantity == null ||
                returnedQuantity.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid returned quantity");
        }

        if (refundAmount == null ||
                refundAmount.signum() < 0) {
            throw new IllegalArgumentException(
                    "Invalid refund amount");
        }

        if (reversedTax == null ||
                reversedTax.signum() < 0) {
            throw new IllegalArgumentException(
                    "Invalid reversed tax");
        }

        this.originalSaleLineId = originalSaleLineId;
        this.returnedQuantity = returnedQuantity;
        this.refundAmount = refundAmount;
        this.reversedTax = reversedTax;
        this.restock = restock;
    }

    public BigDecimal getRefundAmount() {
        return refundAmount.add(reversedTax);
    }

    public int getOriginalSaleLineId() {
        return originalSaleLineId;
    }

    public BigDecimal getReturnedQuantity() {
        return returnedQuantity;
    }

    public BigDecimal getRefundAmountBeforeTax() {
        return refundAmount;
    }

    public BigDecimal getReversedTax() {
        return reversedTax;
    }

    public boolean isRestock() {
        return restock;
    }
}
