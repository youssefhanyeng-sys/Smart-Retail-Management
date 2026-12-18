package transaction.purchase;

import transaction.Transaction;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** A received supplier purchase: increases inventory, is not immediate COGS. */
public class Purchase extends Transaction {
    private final String supplierId;
    private final String invoiceNumber;
    private final LocalDate receivedDate;
    private final List<PurchaseItem> items;
    private final BigDecimal amountPaid;
    private final String paymentReference;
    private final String shiftId;

    public Purchase(int transactionId, int employeeId, LocalDateTime timestamp,
                    String supplierId, String invoiceNumber, LocalDate receivedDate,
                    List<PurchaseItem> items, BigDecimal amountPaid,
                    String paymentReference, String shiftId) {
        super(transactionId, employeeId, timestamp);
        if (supplierId == null || supplierId.isBlank()) {
            throw new IllegalArgumentException("Supplier ID is required");
        }
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new IllegalArgumentException("Invoice number is required");
        }
        if (receivedDate == null) {
            throw new IllegalArgumentException("Received date is required");
        }
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("A purchase needs at least one item");
        }
        if (amountPaid == null || amountPaid.signum() < 0) {
            throw new IllegalArgumentException("Amount paid must not be negative");
        }
        this.supplierId = supplierId;
        this.invoiceNumber = invoiceNumber.trim();
        this.receivedDate = receivedDate;
        this.items = new ArrayList<>(items);
        this.amountPaid = amountPaid;
        this.paymentReference = paymentReference == null ? "" : paymentReference;
        this.shiftId = shiftId;
    }

    /** Sum of all line acquisition costs (no rounding here; round at posting). */
    @Override
    public BigDecimal getTotal() {
        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseItem item : items) {
            total = total.add(item.calculateSubtotal());
        }
        return total;
    }

    @Override
    public String getTransactionType() { return "PURCHASE"; }

    public String getSupplierId() { return supplierId; }
    public String getInvoiceNumber() { return invoiceNumber; }
    public LocalDate getReceivedDate() { return receivedDate; }
    public List<PurchaseItem> getItems() { return Collections.unmodifiableList(items); }
    public BigDecimal getAmountPaid() { return amountPaid; }
    public String getPaymentReference() { return paymentReference; }
    public String getShiftId() { return shiftId; }
}
