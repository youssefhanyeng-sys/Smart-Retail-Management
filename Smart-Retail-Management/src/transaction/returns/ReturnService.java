package transaction.returns;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import payment.PaymentMethod;
import payment.PaymentResult;
import payment.PaymentStatus;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;

public class ReturnService {

    // ================= EXTERNAL DEPENDENCIES =================

    public interface Context {

        Sale findSale(int saleId);

        int authorizedId(
                Employee employee,
                Permission permission);

        int currentShiftId(int employeeId);

        boolean validReturnQuantity(
                SaleItem item,
                BigDecimal quantity);

        boolean canRestock(
                Sale sale,
                SaleItem item,
                BigDecimal quantity);

        void restoreInventory(
                Sale sale,
                Return transaction);

        /** An owner may approve their own refund; everyone else needs a second person. */
        default boolean mayApproveOwnRefund(Employee approver) {
            return false;
        }

        /** The time stamped on new returns. */
        default LocalDateTime now() {
            return LocalDateTime.now();
        }
    }

    // ================= ATTRIBUTES =================

    private final Context context;

    private final IdGenerator ids;

    private final Map<Integer, List<Return>> returnHistory =
            new HashMap<>();

    private final Set<Integer> processedRequests =
            new HashSet<>();

    private final Set<Integer> pendingRequests =
            new HashSet<>();

    private final Set<Integer> blockedSales =
            new HashSet<>();

    // ================= CONSTRUCTORS =================

    // Preserves compatibility with existing calculation tests.

    public ReturnService() {

        this.context = null;
        this.ids = null;
    }

    // Constructor for integrated refund processing.

    public ReturnService(
            Context context,
            IdGenerator ids) {

        this.context = Objects.requireNonNull(context);

        this.ids = Objects.requireNonNull(ids);
    }

    // ================= SAVED HISTORY =================

    /**
     * Loads refunds that were already saved, so limits on quantities and amounts
     * hold across restarts. Call once, before processing new returns.
     */
    public synchronized void loadHistory(
            Collection<Return> savedReturns) {

        if (!returnHistory.isEmpty()) {
            throw new IllegalStateException(
                    "Return history is already loaded");
        }
        for (Return saved : savedReturns) {
            addToHistory(saved);
        }
    }

    private void addToHistory(Return refund) {
        int saleId = refund.getOriginalSaleId();
        if (!returnHistory.containsKey(saleId)) {
            returnHistory.put(saleId, new ArrayList<>());
        }
        returnHistory.get(saleId).add(refund);
    }

    // ================= CONFIGURATION CHECK =================

    private void requireConfiguration() {

        if (context == null || ids == null) {

            throw new IllegalStateException(
                    "Return service is not configured");
        }
    }

    // ================= FIND ORIGINAL SALE =================

    private Sale requireSale(ReturnRequest request) {

        requireConfiguration();

        if (request == null) {

            throw new IllegalArgumentException(
                    "Return request is required");
        }

        Sale sale = context.findSale(
                request.getOriginalSaleId());

        if (sale == null ||
                sale.getTransactionId() !=
                        request.getOriginalSaleId()) {

            throw new IllegalArgumentException(
                    "Original sale not found");
        }

        if (sale.getPayment().getStatus()
                != PaymentStatus.APPROVED) {

            throw new IllegalStateException(
                    "Original payment was not approved");
        }

        return sale;
    }

    // ================= FIND ORIGINAL SALE ITEM =================

    private SaleItem findSaleItem(
            Sale sale,
            int saleLineId) {

        for (SaleItem item : sale.getItems()) {

            if (item.getSaleLineId() == saleLineId) {

                return item;
            }
        }

        throw new IllegalArgumentException(
                "Sale item not found");
    }

    // ================= RETURN HISTORY =================

    public synchronized List<Return> getReturnHistory(
            int saleId) {

        if (saleId <= 0) {

            throw new IllegalArgumentException(
                    "Invalid sale ID");
        }

        return List.copyOf(
                returnHistory.getOrDefault(
                        saleId,
                        List.of()
                )
        );
    }

    // ================= PREVIOUS RETURN ITEMS =================

    private List<ReturnItem> previousItems(
            int saleId) {

        List<ReturnItem> items = new ArrayList<>();

        for (Return transaction :
                getReturnHistory(saleId)) {

            items.addAll(transaction.getItems());
        }

        return List.copyOf(items);
    }

    // ================= CALCULATE INDIVIDUAL REFUND =================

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

        // Collect previous returns for this sale line.

        for (ReturnItem previous : previousReturns) {

            if (previous == null) {

                throw new IllegalArgumentException(
                        "Invalid previous return");
            }

            if (previous.getOriginalSaleLineId()
                    != originalItem.getSaleLineId()) {

                continue;
            }

            previousQuantity = previousQuantity.add(
                    previous.getReturnedQuantity());

            previousRefund = previousRefund.add(
                    previous.getRefundAmountBeforeTax());

            previousTax = previousTax.add(
                    previous.getReversedTax());
        }

        // Calculate cumulative returned quantity.

        BigDecimal cumulativeQuantity =
                previousQuantity.add(returnedQuantity);

        BigDecimal originalQuantity =
                originalItem.getQuantity();

        if (cumulativeQuantity.compareTo(
                originalQuantity) > 0) {

            throw new IllegalArgumentException(
                    "Return exceeds remaining sold quantity");
        }

        // Retrieve posted financial values.

        BigDecimal originalNet =
                originalItem.getNetAmount()
                        .setScale(
                                2,
                                RoundingMode.UNNECESSARY
                        );

        BigDecimal originalTax =
                originalItem.getAllocatedTax()
                        .setScale(
                                2,
                                RoundingMode.UNNECESSARY
                        );

        // Validate previous refund totals.

        if (previousRefund.compareTo(originalNet) > 0 ||

                previousTax.compareTo(originalTax) > 0) {

            throw new IllegalStateException(
                    "Invalid previous refund history");
        }

        // Validate historical financial reconciliation.

        BigDecimal expectedPreviousRefund =
                originalNet.multiply(previousQuantity)
                        .divide(
                                originalQuantity,
                                2,
                                RoundingMode.HALF_UP
                        );

        BigDecimal expectedPreviousTax =
                originalTax.multiply(previousQuantity)
                        .divide(
                                originalQuantity,
                                2,
                                RoundingMode.HALF_UP
                        );

        if (previousRefund.compareTo(
                expectedPreviousRefund) != 0 ||

                previousTax.compareTo(
                        expectedPreviousTax) != 0) {

            throw new IllegalStateException(
                    "Previous refund history does not reconcile");
        }

        // Calculate cumulative refund.

        BigDecimal cumulativeRefund =
                originalNet.multiply(cumulativeQuantity)
                        .divide(
                                originalQuantity,
                                2,
                                RoundingMode.HALF_UP
                        );

        BigDecimal cumulativeTax =
                originalTax.multiply(cumulativeQuantity)
                        .divide(
                                originalQuantity,
                                2,
                                RoundingMode.HALF_UP
                        );

        // Deduct previously refunded amounts.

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

    // ================= PREPARE RETURN ITEMS =================

    private List<ReturnItem> prepareItems(
            ReturnRequest request,
            Sale sale) {

        if (processedRequests.contains(
                request.getRequestId())) {

            throw new IllegalStateException(
                    "Return request already processed");
        }

        if (pendingRequests.contains(
                request.getRequestId())) {

            throw new IllegalStateException(
                    "Return request is already pending");
        }

        if (blockedSales.contains(
                sale.getTransactionId())) {

            throw new IllegalStateException(
                    "Sale requires refund reconciliation");
        }

        List<ReturnItem> previous =
                previousItems(sale.getTransactionId());

        List<ReturnItem> prepared =
                new ArrayList<>();

        for (ReturnRequest.RequestedItem requested :
                request.getItems()) {

            SaleItem original = findSaleItem(
                    sale,
                    requested.getOriginalSaleLineId()
            );

            // Validate quantity according to product type.

            if (!context.validReturnQuantity(
                    original,
                    requested.getQuantity())) {

                throw new IllegalArgumentException(
                        "Invalid quantity for product type");
            }

            // Validate inventory restoration eligibility.

            if (requested.isRestock() &&

                    !context.canRestock(
                            sale,
                            original,
                            requested.getQuantity())) {

                throw new IllegalArgumentException(
                        "Product cannot be restocked");
            }

            ReturnItem item = calculateReturnItem(
                    original,
                    previous,
                    requested.getQuantity(),
                    requested.isRestock()
            );

            prepared.add(item);
        }

        return List.copyOf(prepared);
    }

    // ================= SUM REFUND ITEMS =================

    private BigDecimal totalRefund(
            List<ReturnItem> items) {

        BigDecimal total = BigDecimal.ZERO;

        for (ReturnItem item : items) {

            total = total.add(
                    item.getRefundAmount());
        }

        return total.setScale(
                2,
                RoundingMode.UNNECESSARY
        );
    }

    // ================= VERIFY TOTAL REFUND =================

    private void validateRefundTotal(
            Sale sale,
            BigDecimal refund) {

        BigDecimal previouslyRefunded =
                BigDecimal.ZERO;

        for (Return transaction :
                getReturnHistory(sale.getTransactionId())) {

            previouslyRefunded =
                    previouslyRefunded.add(
                            transaction.getTotal());
        }

        BigDecimal cumulativeRefund =
                previouslyRefunded.add(refund);

        if (cumulativeRefund.compareTo(
                sale.getTotal()) > 0) {

            throw new IllegalStateException(
                    "Refund exceeds original payment");
        }
    }

    // ================= CALCULATE COMPLETE REFUND =================

    public synchronized BigDecimal calculateRefund(
            ReturnRequest request) {

        Sale sale = requireSale(request);

        List<ReturnItem> items =
                prepareItems(request, sale);

        BigDecimal refund = totalRefund(items);

        validateRefundTotal(sale, refund);

        return refund;
    }

    // ================= VALIDATE RETURN =================

    public synchronized boolean validateReturn(
            ReturnRequest request) {

        requireConfiguration();

        try {

            calculateRefund(request);

            return true;

        } catch (IllegalArgumentException exception) {

            return false;
        } catch (IllegalStateException exception) {

            return false;
        } catch (ArithmeticException exception) {

            return false;
        }
    }

    // ================= EMPLOYEE AUTHORIZATION =================

    private int requirePermission(
            Employee employee,
            Permission permission) {

        if (employee == null) {

            throw new SecurityException(
                    "Employee is required");
        }

        int employeeId =
                context.authorizedId(
                        employee,
                        permission
                );

        if (employeeId <= 0) {

            throw new SecurityException(
                    "Missing permission: " + permission);
        }

        return employeeId;
    }

    // ================= PROCESS RETURN =================

    public synchronized Return processReturn(
            Employee actor,
            Employee approver,
            ReturnRequest request,
            PaymentMethod method) {

        requireConfiguration();

        // 1. Verify employee permissions.

        int actorId = requirePermission(
                actor,
                Permission.PROCESS_REFUND
        );

        int approverId = requirePermission(
                approver,
                Permission.APPROVE_REFUND
        );

        // 2. Prevent self-approval.

        if (actorId == approverId
                && !context.mayApproveOwnRefund(approver)) {

            throw new SecurityException(
                    "Refund requires a separate approver");
        }

        // 3. Validate payment method.

        if (method == null) {

            throw new IllegalArgumentException(
                    "Payment method is required");
        }

        // 4. Retrieve original sale.

        Sale sale = requireSale(request);

        PaymentResult originalPayment =
                sale.getPayment();

        if (!originalPayment.getPaymentMethod()
                .equals(method.getMethodName())) {

            throw new IllegalArgumentException(
                    "Refund method must match original payment");
        }

        // 5. Validate shift.

        int shiftId =
                context.currentShiftId(actorId);

        if (shiftId < 0) {

            throw new IllegalStateException(
                    "Invalid shift");
        }

        // 6. Prepare return items.

        List<ReturnItem> items =
                prepareItems(request, sale);

        // 7. Calculate refund amount.

        BigDecimal refundAmount =
                totalRefund(items);

        validateRefundTotal(
                sale,
                refundAmount
        );

        // Existing payment methods require positive refunds.

        if (refundAmount.signum() <= 0) {

            throw new IllegalStateException(
                    "Zero-value return requires separate handling");
        }

        // 8. Generate return transaction ID.

        int transactionId =
                ids.nextId(
                        IdGenerator.Category.TRANSACTION);

        // 9. Reserve request against repeated processing.

        pendingRequests.add(
                request.getRequestId());

        blockedSales.add(
                sale.getTransactionId());

        // 10. Process refund.

        PaymentResult refundResult =
                method.refund(
                        refundAmount,
                        originalPayment.getReference()
                );

        // A definite decline allows a later retry.

        if (refundResult != null &&

                refundResult.getStatus()
                        == PaymentStatus.DECLINED) {

            pendingRequests.remove(
                    request.getRequestId());

            blockedSales.remove(
                    sale.getTransactionId());

            throw new IllegalStateException(
                    "Refund was declined");
        }

        // Unknown outcomes remain blocked for reconciliation.

        if (refundResult == null ||

                refundResult.getStatus()
                        != PaymentStatus.REFUNDED ||

                refundResult.getRequestedAmount()
                        .compareTo(refundAmount) != 0 ||

                !originalPayment.getReference().equals(
                        refundResult.getExternalReference()) ||

                !originalPayment.getPaymentMethod().equals(
                        refundResult.getPaymentMethod())) {

            throw new IllegalStateException(
                    "Refund requires manual reconciliation");
        }

        // 11. Create immutable return transaction.

        Return transaction = new Return(
                transactionId,
                actorId,
                context.now(),
                sale.getTransactionId(),
                approverId,
                request.getReason(),
                shiftId,
                items,
                refundResult
        );

        // 12. Record successful refund.

        addToHistory(transaction);

        processedRequests.add(
                request.getRequestId());

        // 13. Restore eligible inventory.

        if (request.requiresRestocking()) {

            context.restoreInventory(
                    sale,
                    transaction
            );
        }

        // 14. Complete processing.

        pendingRequests.remove(
                request.getRequestId());

        blockedSales.remove(
                sale.getTransactionId());

        return transaction;
    }

    // ================= REQUEST STATUS =================

    public synchronized boolean isProcessed(
            int requestId) {

        return processedRequests.contains(requestId);
    }

    public synchronized boolean requiresReconciliation(
            int saleId) {

        return blockedSales.contains(saleId);
    }
}