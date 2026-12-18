
package transaction.sale;

import transaction.Transaction;
import payment.PaymentResult;
import payment.PaymentStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

public final class Sale extends Transaction {

    private final int orderId;
    private final int customerId;
    private final int shiftId;
    private final List<SaleItem> items;

    private final BigDecimal grossAmount;
    private final BigDecimal discount;
    private final BigDecimal taxAmount;
    private final BigDecimal totalAmount;

    private final PaymentResult payment;

    public Sale(
            int transactionId,
            int employeeId,
            LocalDateTime timestamp,
            int orderId,
            int customerId,
            int shiftId,
            List<SaleItem> items,
            PaymentResult payment
    ) {

        super(transactionId, employeeId, timestamp);

        if (orderId <= 0) {
            throw new IllegalArgumentException("Invalid order ID");
        }

        if (customerId < 0) {
            throw new IllegalArgumentException("Invalid customer ID");
        }

        if (shiftId < 0) {
            throw new IllegalArgumentException("Invalid shift ID");
        }

        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException(
                    "Sale must contain at least one item");
        }

        if (payment == null ||
                payment.getStatus() != PaymentStatus.APPROVED) {
            throw new IllegalArgumentException(
                    "Sale requires an approved payment");
        }

        this.orderId = orderId;
        this.customerId = customerId;
        this.shiftId = shiftId;
        this.payment = payment;

        List<SaleItem> originalItems = List.copyOf(items);

        Set<Integer> lineIds = new HashSet<>();

        BigDecimal exactTax = BigDecimal.ZERO;

        // Validate unique line IDs and calculate exact total tax.

        for (SaleItem item : originalItems) {

            if (!lineIds.add(item.getSaleLineId())) {
                throw new IllegalArgumentException(
                        "Duplicate sale line ID");
            }

            exactTax = exactTax.add(
                    item.getAllocatedTax());
        }

        // Prepare cumulative exact amounts.

        BigDecimal cumulativeTax = BigDecimal.ZERO;

        BigDecimal cumulativeDiscount = BigDecimal.ZERO;

        BigDecimal cumulativeNetPlusTax = exactTax;

        // Prepare previous rounded cumulative amounts.

        BigDecimal previousRoundedTax =
                roundMoney(BigDecimal.ZERO);

        BigDecimal previousRoundedDiscount =
                roundMoney(BigDecimal.ZERO);

        BigDecimal previousRoundedNetPlusTax =
                roundMoney(exactTax);

        BigDecimal recordedGross = BigDecimal.ZERO;

        List<SaleItem> postedItems = new ArrayList<>();

        // Allocate monetary rounding across sale lines.

        for (SaleItem item : originalItems) {

            cumulativeTax = cumulativeTax.add(
                    item.getAllocatedTax());

            cumulativeDiscount = cumulativeDiscount.add(
                    item.getAllocatedDiscount());

            cumulativeNetPlusTax = cumulativeNetPlusTax.add(
                    item.getNetAmount());

            BigDecimal roundedTax =
                    roundMoney(cumulativeTax);

            BigDecimal roundedDiscount =
                    roundMoney(cumulativeDiscount);

            BigDecimal roundedNetPlusTax =
                    roundMoney(cumulativeNetPlusTax);

            // Calculate the amount assigned to this line.

            BigDecimal postedTax =
                    roundedTax.subtract(previousRoundedTax);

            BigDecimal postedDiscount =
                    roundedDiscount.subtract(
                            previousRoundedDiscount);

            BigDecimal postedNet =
                    roundedNetPlusTax.subtract(
                            previousRoundedNetPlusTax);

            // Create the immutable posted sale item.

            SaleItem postedItem = new SaleItem(
                    item,
                    postedNet,
                    postedDiscount,
                    postedTax
            );

            postedItems.add(postedItem);

            recordedGross = recordedGross.add(
                    postedItem.getGrossAmount());

            // Save cumulative values for the next line.

            previousRoundedTax = roundedTax;

            previousRoundedDiscount = roundedDiscount;

            previousRoundedNetPlusTax = roundedNetPlusTax;
        }

        this.items = List.copyOf(postedItems);

        this.grossAmount = recordedGross;

        this.discount = previousRoundedDiscount;

        this.taxAmount = previousRoundedTax;

        this.totalAmount = grossAmount
                .subtract(discount)
                .add(taxAmount);

        if (payment.getRequestedAmount()
                .compareTo(totalAmount) != 0) {

            throw new IllegalArgumentException(
                    "Payment amount does not match sale total");
        }
    }

    private static BigDecimal roundMoney(BigDecimal amount) {

        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    public BigDecimal getTotal() {
        return totalAmount;
    }

    public BigDecimal getNetRevenue() {
        return grossAmount.subtract(discount);
    }

    public BigDecimal getCostOfGoodsSold() {

        BigDecimal totalCost = BigDecimal.ZERO;

        for (SaleItem item : items) {

            totalCost = totalCost.add(
                    item.getRecordedCost());
        }

        return totalCost;
    }

    @Override
    public String getTransactionType() {
        return "SALE";
    }

    public int getOrderId() {
        return orderId;
    }

    public int getCustomerId() {
        return customerId;
    }

    public int getShiftId() {
        return shiftId;
    }

    public List<SaleItem> getItems() {
        return items;
    }

    public BigDecimal getGrossAmount() {
        return grossAmount;
    }

    public BigDecimal getDiscount() {
        return discount;
    }

    public BigDecimal getTaxAmount() {
        return taxAmount;
    }

    public PaymentResult getPayment() {
        return payment;
    }
}
