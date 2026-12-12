package transaction.sale;

import transaction.Transaction;
import payment.PaymentResult;
import payment.PaymentStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

public final class Sale extends Transaction {

    private final String orderId;
    private final String customerId;
    private final String shiftId;
    private final List<SaleItem> items;
    private final BigDecimal grossAmount;
    private final BigDecimal discount;
    private final BigDecimal taxAmount;
    private final BigDecimal totalAmount;
    private final PaymentResult payment;

    public Sale(String transactionId,
                String employeeId,
                LocalDateTime timestamp,
                String notes,
                String orderId,
                String customerId,
                String shiftId,
                List<SaleItem> items,
                PaymentResult payment) {

        super(transactionId, employeeId, timestamp, notes);

        if (orderId == null || orderId.isBlank()) {
            throw new IllegalArgumentException("Invalid order ID");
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
        this.items = List.copyOf(items);
        this.payment = payment;

        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal totalDiscount = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;

        Set<String> lineIds = new HashSet<>();

        for (SaleItem item : this.items) {

            if (!lineIds.add(item.getSaleLineId())) {
                throw new IllegalArgumentException(
                        "Duplicate sale line ID");
            }

            gross = gross.add(
                    item.getQuantity().multiply(
                            item.getOriginalUnitPrice()));

            totalDiscount = totalDiscount.add(
                    item.getAllocatedDiscount());

            totalTax = totalTax.add(
                    item.getAllocatedTax());
        }

        this.grossAmount = gross;
        this.discount = totalDiscount;
        this.taxAmount = totalTax;

        this.totalAmount = grossAmount
                .subtract(discount)
                .add(taxAmount)
                .setScale(2, RoundingMode.HALF_UP);

        if (payment.getRequestedAmount()
                .compareTo(totalAmount) != 0) {

            throw new IllegalArgumentException(
                    "Payment amount does not match sale total");
        }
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

    public String getOrderId() {
        return orderId;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getShiftId() {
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