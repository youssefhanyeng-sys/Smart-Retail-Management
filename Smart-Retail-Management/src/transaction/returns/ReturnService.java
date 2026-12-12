package transaction.returns;

import transaction.sale.SaleItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

public class ReturnService {

    public ReturnItem calculateReturnItem(
            SaleItem originalItem,
            List<ReturnItem> previousReturns,
            BigDecimal returnedQuantity,
            boolean restock) {

        if (originalItem == null) {
            throw new IllegalArgumentException(
                    "Original sale item is required");
        }

        if (previousReturns == null) {
            throw new IllegalArgumentException(
                    "Previous returns list is required");
        }

        if (returnedQuantity == null ||
                returnedQuantity.signum() <= 0) {
            throw new IllegalArgumentException(
                    "Invalid returned quantity");
        }

        BigDecimal previousQuantity = BigDecimal.ZERO;
        BigDecimal previousRefund = BigDecimal.ZERO;
        BigDecimal previousTax = BigDecimal.ZERO;

        for (ReturnItem previous : previousReturns) {

            if (previous == null) {
                throw new IllegalArgumentException(
                        "Invalid previous return");
            }

            if (!previous.getOriginalSaleLineId()
                    .equals(originalItem.getSaleLineId())) {
                continue;
            }

            previousQuantity = previousQuantity.add(
                    previous.getReturnedQuantity());

            previousRefund = previousRefund.add(
                    previous.getRefundAmountBeforeTax());

            previousTax = previousTax.add(
                    previous.getReversedTax());
        }

        BigDecimal cumulativeQuantity =
                previousQuantity.add(returnedQuantity);

        BigDecimal originalQuantity =
                originalItem.getQuantity();

        if (cumulativeQuantity.compareTo(originalQuantity) > 0) {
            throw new IllegalArgumentException(
                    "Return exceeds remaining sold quantity");
        }

        BigDecimal originalNet =
                originalItem.getNetAmount()
                        .setScale(2, RoundingMode.UNNECESSARY);

        BigDecimal originalTax =
                originalItem.getAllocatedTax()
                        .setScale(2, RoundingMode.UNNECESSARY);

        if (previousRefund.compareTo(originalNet) > 0 ||
                previousTax.compareTo(originalTax) > 0) {
            throw new IllegalStateException(
                    "Invalid previous refund history");
        }

        // Validate previous cumulative refund amounts

        BigDecimal expectedPreviousRefund =
                originalNet.multiply(previousQuantity)
                        .divide(originalQuantity,
                                2, RoundingMode.HALF_UP);

        BigDecimal expectedPreviousTax =
                originalTax.multiply(previousQuantity)
                        .divide(originalQuantity,
                                2, RoundingMode.HALF_UP);

        if (previousRefund.compareTo(expectedPreviousRefund) != 0 ||
                previousTax.compareTo(expectedPreviousTax) != 0) {

            throw new IllegalStateException(
                    "Previous refund history does not reconcile");
        }

        // Calculate new cumulative refund amounts

        BigDecimal cumulativeRefund =
                originalNet.multiply(cumulativeQuantity)
                        .divide(originalQuantity,
                                2, RoundingMode.HALF_UP);

        BigDecimal cumulativeTax =
                originalTax.multiply(cumulativeQuantity)
                        .divide(originalQuantity,
                                2, RoundingMode.HALF_UP);

        BigDecimal refundAmount =
                cumulativeRefund.subtract(previousRefund);

        BigDecimal reversedTax =
                cumulativeTax.subtract(previousTax);

        if (refundAmount.signum() < 0 ||
                reversedTax.signum() < 0) {
            throw new IllegalStateException(
                    "Inconsistent previous refund amounts");
        }

        return new ReturnItem(
                originalItem.getSaleLineId(),
                returnedQuantity,
                refundAmount,
                reversedTax,
                restock
        );
    }
}