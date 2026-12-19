package transaction.purchase;

import persistence.AppState;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import inventory.InventoryManager;
import inventory.StockMovement;
import supplier.Supplier;
import supplier.SupplierManager;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.BiPredicate;

/** Records received supplier purchases: validates, creates lots and movements, keeps history. */
public final class PurchaseService {
    private final Clock clock;
    private final IdGenerator ids;
    private final BiPredicate<Employee, Permission> allowed;
    private final InventoryManager inventory;
    private final SupplierManager suppliers;
    private final AppState state;

    /**
     * Purchases are kept as transactions in the shop's AppState; the new lots and
     * movements stay in the given inventory until the caller writes them back.
     */
    public PurchaseService(AppState state, Clock clock, IdGenerator ids,
                           BiPredicate<Employee, Permission> allowed,
                           InventoryManager inventory, SupplierManager suppliers) {
        this.state = Objects.requireNonNull(state);
        this.clock = Objects.requireNonNull(clock);
        this.ids = Objects.requireNonNull(ids);
        this.allowed = Objects.requireNonNull(allowed);
        this.inventory = Objects.requireNonNull(inventory);
        this.suppliers = Objects.requireNonNull(suppliers);
    }

    private void require(Employee actor, Permission permission) {
        if (actor == null || !allowed.test(actor, permission)) {
            throw new SecurityException("Missing permission: " + permission);
        }
    }

    /**
     * Receives a purchase: one new lot and one positive PURCHASE movement per line.
     * Nothing changes if any check fails. Quantities and unit costs are per stock BASE unit.
     */
    public synchronized Purchase receivePurchase(Employee actor, String supplierId,
                                                 String invoiceNumber, LocalDate receivedDate,
                                                 List<PurchaseItem> items, BigDecimal amountPaid,
                                                 String paymentReference, String shiftId) {
        require(actor, Permission.RECORD_PURCHASE);
        int employeeId = Integer.parseInt(actor.getEmployeeId());

        Supplier supplier = suppliers.findSupplier(supplierId);
        if (!supplier.isActive()) {
            throw new IllegalStateException("Supplier is inactive: " + supplierId);
        }
        if (invoiceNumber == null || invoiceNumber.isBlank()) {
            throw new IllegalArgumentException("Invoice number is required");
        }
        if (isDuplicateInvoice(supplierId, invoiceNumber)) {
            throw new IllegalArgumentException("Duplicate invoice " + invoiceNumber.trim()
                    + " for supplier " + supplierId);
        }

        // Build the transaction first so every format/amount check runs before any stock changes.
        Purchase purchase = new Purchase(ids.nextId(IdGenerator.Category.TRANSACTION),
                employeeId, LocalDateTime.now(clock), supplierId, invoiceNumber,
                receivedDate, items, amountPaid, paymentReference, shiftId);
        if (purchase.getAmountPaid().compareTo(purchase.getTotal()) > 0) {
            throw new IllegalArgumentException("Amount paid exceeds the purchase total");
        }

        inventory.receivePurchase(purchase);   // validates all lines, then applies all or nothing
        state.addTransaction(purchase);
        return purchase;
    }

    private boolean isDuplicateInvoice(String supplierId, String invoiceNumber) {
        String wanted = invoiceNumber.trim();
        for (Purchase existing : purchases()) {
            if (existing.getSupplierId().equals(supplierId)
                    && existing.getInvoiceNumber().equalsIgnoreCase(wanted)) {
                return true;
            }
        }
        return false;
    }

    public synchronized Purchase findPurchase(int transactionId) {
        for (Purchase purchase : purchases()) {
            if (purchase.getTransactionId() == transactionId) {
                return purchase;
            }
        }
        throw new IllegalArgumentException("Unknown purchase: " + transactionId);
    }

    /** Committed purchase history for managers and owners. */
    public synchronized List<Purchase> getPurchaseHistory(Employee actor) {
        require(actor, Permission.RECORD_PURCHASE);
        return purchases();
    }

    private List<Purchase> purchases() {
        return state.getTransactions().stream()
                .filter(Purchase.class::isInstance).map(Purchase.class::cast).toList();
    }

    /** Movements created by one purchase (for stock/cost reports). */
    public List<StockMovement> getMovementsFor(int transactionId) {
        String id = Integer.toString(transactionId);
        return inventory.getLedger().stream()
                .filter(m -> id.equals(m.getTransactionId()))
                .toList();
    }
}
