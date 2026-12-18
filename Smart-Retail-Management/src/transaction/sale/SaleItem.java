package transaction.sale;

import java.math.BigDecimal;

public final class SaleItem {

    private final String saleLineId;
    private final String productId;
    private final String productName;
    private final String variantDescription;
    private final String selectedOptions;
    private final BigDecimal quantity;
    private final BigDecimal originalUnitPrice;
    private final BigDecimal allocatedDiscount;
    private final BigDecimal allocatedTax;
    private final BigDecimal recordedCost;

    private final BigDecimal netAmount;

    public SaleItem(String saleLineId,
                    String productId,
                    String productName,
                    String variantDescription,
                    String selectedOptions,
                    BigDecimal quantity,
                    BigDecimal originalUnitPrice,
                    BigDecimal allocatedDiscount,
                    BigDecimal allocatedTax,
                    BigDecimal recordedCost) {

        if (saleLineId == null || saleLineId.isBlank()) {
            throw new IllegalArgumentException("Invalid sale line ID");
        }

        if (productId == null || productId.isBlank()) {
            throw new IllegalArgumentException("Invalid product ID");
        }

        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("Invalid product name");
        }

        if (quantity == null || quantity.signum() <= 0) {
            throw new IllegalArgumentException("Invalid quantity");
        }

        if (originalUnitPrice == null ||
                originalUnitPrice.signum() < 0) {
            throw new IllegalArgumentException("Invalid unit price");
        }

        if (allocatedDiscount == null ||
                allocatedDiscount.signum() < 0) {
            throw new IllegalArgumentException("Invalid discount");
        }

        if (allocatedTax == null ||
                allocatedTax.signum() < 0) {
            throw new IllegalArgumentException("Invalid tax");
        }

        if (recordedCost == null ||
                recordedCost.signum() < 0) {
            throw new IllegalArgumentException("Invalid recorded cost");
        }

        BigDecimal grossAmount =
                quantity.multiply(originalUnitPrice);

        if (allocatedDiscount.compareTo(grossAmount) > 0) {
            throw new IllegalArgumentException(
                    "Discount exceeds gross amount");
        }

        this.saleLineId = saleLineId;
        this.productId = productId;
        this.productName = productName;

        this.variantDescription =
                variantDescription == null ? "" : variantDescription;

        this.selectedOptions =
                selectedOptions == null ? "" : selectedOptions;

        this.quantity = quantity;
        this.originalUnitPrice = originalUnitPrice;
        this.allocatedDiscount = allocatedDiscount;
        this.allocatedTax = allocatedTax;
        this.recordedCost = recordedCost;

        this.netAmount = grossAmount.subtract(allocatedDiscount);
    }

    // Creates an immutable snapshot of the posted monetary amounts.

    SaleItem(SaleItem original,
             BigDecimal postedNetAmount,
             BigDecimal postedDiscount,
             BigDecimal postedTax) {

        this.saleLineId = original.saleLineId;
        this.productId = original.productId;
        this.productName = original.productName;
        this.variantDescription = original.variantDescription;
        this.selectedOptions = original.selectedOptions;
        this.quantity = original.quantity;
        this.originalUnitPrice = original.originalUnitPrice;
        this.recordedCost = original.recordedCost;

        this.netAmount = postedNetAmount;
        this.allocatedDiscount = postedDiscount;
        this.allocatedTax = postedTax;
    }

    public BigDecimal getGrossAmount() {
        return netAmount.add(allocatedDiscount);
    }

    public BigDecimal getNetAmount() {
        return netAmount;
    }

    public BigDecimal getRefundableAmount() {
        return netAmount.add(allocatedTax);
    }

    public String getSaleLineId() {
        return saleLineId;
    }

    public String getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public String getVariantDescription() {
        return variantDescription;
    }

    public String getSelectedOptions() {
        return selectedOptions;
    }

    public BigDecimal getQuantity() {
        return quantity;
    }

    public BigDecimal getOriginalUnitPrice() {
        return originalUnitPrice;
    }

    public BigDecimal getAllocatedDiscount() {
        return allocatedDiscount;
    }

    public BigDecimal getAllocatedTax() {
        return allocatedTax;
    }

    public BigDecimal getRecordedCost() {
        return recordedCost;
    }
}