package receipt;

import transaction.sale.Sale;
import transaction.sale.SaleItem;
import payment.PaymentResult;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class Receipt {

    private final String receiptId;
    private final String saleId;
    private final String orderNumber;
    private final String customerName;
    private final String cashierName;
    private final String storeName;
    private final String storeAddress;
    private final String currency;
    private final LocalDateTime issuedAt;
    private final List<SaleItem> items;
    private final BigDecimal subtotal;
    private final BigDecimal discount;
    private final BigDecimal tax;
    private final BigDecimal total;
    private final PaymentResult payment;

    public Receipt(String receiptId,
                   Sale sale,
                   String orderNumber,
                   String customerName,
                   String cashierName,
                   String storeName,
                   String storeAddress,
                   String currency,
                   LocalDateTime issuedAt) {

        if (receiptId == null || receiptId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid receipt ID");
        }

        if (sale == null) {
            throw new IllegalArgumentException(
                    "Sale is required");
        }

        if (orderNumber == null || orderNumber.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid order number");
        }

        if (cashierName == null || cashierName.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid cashier name");
        }

        if (storeName == null || storeName.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid store name");
        }

        if (currency == null || currency.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid currency");
        }

        if (issuedAt == null) {
            throw new IllegalArgumentException(
                    "Invalid receipt timestamp");
        }

        this.receiptId = receiptId;
        this.saleId = sale.getTransactionId();
        this.orderNumber = orderNumber;

        this.customerName =
                customerName == null || customerName.isBlank()
                        ? "Guest" : customerName;

        this.cashierName = cashierName;
        this.storeName = storeName;

        this.storeAddress =
                storeAddress == null ? "" : storeAddress;

        this.currency = currency;
        this.issuedAt = issuedAt;

        this.items = List.copyOf(sale.getItems());

        this.subtotal = sale.getGrossAmount();
        this.discount = sale.getDiscount();
        this.tax = sale.getTaxAmount();
        this.total = sale.getTotal();
        this.payment = sale.getPayment();
    }

    public String formatReceipt() {

        StringBuilder receipt = new StringBuilder();

        DateTimeFormatter formatter =
                DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

        receipt.append(storeName).append("\n");
        receipt.append(storeAddress).append("\n");
        receipt.append("--------------------------------\n");

        receipt.append("Receipt: ")
                .append(receiptId).append("\n");

        receipt.append("Sale: ")
                .append(saleId).append("\n");

        receipt.append("Order: ")
                .append(orderNumber).append("\n");

        receipt.append("Date: ")
                .append(issuedAt.format(formatter)).append("\n");

        receipt.append("Customer: ")
                .append(customerName).append("\n");

        receipt.append("Cashier: ")
                .append(cashierName).append("\n");

        receipt.append("--------------------------------\n");

        for (SaleItem item : items) {

            receipt.append(item.getProductName())
                    .append("\n");

            if (!item.getVariantDescription().isBlank()) {
                receipt.append("Variant: ")
                        .append(item.getVariantDescription())
                        .append("\n");
            }

            if (!item.getSelectedOptions().isBlank()) {
                receipt.append("Options: ")
                        .append(item.getSelectedOptions())
                        .append("\n");
            }

            receipt.append("Quantity: ")
                    .append(item.getQuantity().toPlainString())
                    .append("\n");

            receipt.append("Unit price: ")
                    .append(formatMoney(
                            item.getOriginalUnitPrice()))
                    .append("\n");

            receipt.append("Line discount: ")
                    .append(formatMoney(
                            item.getAllocatedDiscount()))
                    .append("\n");

            receipt.append("Line tax: ")
                    .append(formatMoney(
                            item.getAllocatedTax()))
                    .append("\n");

            receipt.append("Line total: ")
                    .append(formatMoney(
                            item.getRefundableAmount()))
                    .append("\n\n");
        }

        receipt.append("--------------------------------\n");

        receipt.append("Subtotal: ")
                .append(formatMoney(subtotal)).append("\n");

        receipt.append("Discount: ")
                .append(formatMoney(discount)).append("\n");

        receipt.append("Tax: ")
                .append(formatMoney(tax)).append("\n");

        receipt.append("Total: ")
                .append(formatMoney(total)).append("\n");

        receipt.append("--------------------------------\n");

        receipt.append("Payment method: ")
                .append(payment.getPaymentMethod())
                .append("\n");

        receipt.append("Payment status: ")
                .append(payment.getStatus())
                .append("\n");

        receipt.append("Received: ")
                .append(formatMoney(
                        payment.getReceivedAmount()))
                .append("\n");

        receipt.append("Change: ")
                .append(formatMoney(payment.getChange()))
                .append("\n");

        receipt.append("Payment reference: ")
                .append(payment.getReference())
                .append("\n");

        receipt.append("--------------------------------\n");
        receipt.append("Thank you for your visit!\n");

        return receipt.toString();
    }

    private String formatMoney(BigDecimal amount) {

        return amount.setScale(2, RoundingMode.HALF_UP)
                .toPlainString() + " " + currency;
    }

    public String getReceiptNumber() {
        return receiptId;
    }

    public String getSaleId() {
        return saleId;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public String getCustomerName() {
        return customerName;
    }

    public String getCashierName() {
        return cashierName;
    }

    public String getStoreName() {
        return storeName;
    }

    public String getStoreAddress() {
        return storeAddress;
    }

    public String getCurrency() {
        return currency;
    }

    public LocalDateTime getIssuedAt() {
        return issuedAt;
    }

    public List<SaleItem> getItems() {
        return items;
    }

    public BigDecimal getSubtotal() {
        return subtotal;
    }

    public BigDecimal getDiscount() {
        return discount;
    }

    public BigDecimal getTax() {
        return tax;
    }

    public BigDecimal getTotal() {
        return total;
    }

    public PaymentResult getPayment() {
        return payment;
    }
}