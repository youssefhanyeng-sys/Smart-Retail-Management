package customer_loyalty;

import persistence.AppState;
import transaction.Transaction;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import util.IdGenerator.Category;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Loyalty accounts and points. Accounts and every points movement are kept in the
 * shop's AppState, so earning and refund reversals are saved with the sale or refund.
 * One point is earned per 10 of net spend, before tax.
 */
public class LoyaltyService {

    private static final BigDecimal SPEND_PER_POINT = BigDecimal.TEN;

    private final AppState state;
    private final CustomerManager customerManager;
    private final IdGenerator idGenerator;
    private final Clock clock;

    public LoyaltyService(AppState state, CustomerManager customerManager, IdGenerator idGenerator, Clock clock) {
        this.state = Objects.requireNonNull(state, "Shop state is required");
        this.customerManager = Objects.requireNonNull(customerManager, "Customer manager is required");
        this.idGenerator = Objects.requireNonNull(idGenerator, "ID Generator is required");
        this.clock = Objects.requireNonNull(clock, "Clock is required");
    }

    public synchronized LoyaltyAccount enrollCustomer(int customerId) {
        Customer customer = customerManager.findById(customerId);
        if (!customer.getActive()) {
            throw new IllegalArgumentException("Only active customers can enroll in loyalty");
        }
        LoyaltyAccount existing = account(customer.getCustomerId());
        if (existing != null) {
            return existing;
        }
        LoyaltyAccount created = new LoyaltyAccount(customer.getCustomerId(), LocalDate.now(clock));
        state.addLoyaltyAccount(created);
        return created;
    }

    /** The customer's account, or null when they have not enrolled. */
    public synchronized LoyaltyAccount findAccount(int customerId) {
        return account(customerManager.findById(customerId).getCustomerId());
    }

    public synchronized boolean earnedOnSale(int saleId) {
        for (LoyaltyMovement loyaltyMovement : state.getLoyaltyMovements()) {
            if (loyaltyMovement.getTransactionId() == saleId && loyaltyMovement.getPointsChange() > 0) {
                return true;
            }
        }
        return false;
    }

    public boolean isActiveCustomer(int customerId) {
        return customerManager.findById(customerId).getActive();
    }

    public int calculateEarnedPoints(Sale sale) {
        return calculateEarnedPointsForSpend(sale.getNetRevenue());
    }

    public int calculateEarnedPointsForSpend(BigDecimal netSpend) {
        return netSpend.max(BigDecimal.ZERO).divideToIntegralValue(SPEND_PER_POINT).intValueExact();
    }

    /**
     * Takes the points a customer spent on this sale off their balance. Points spent are
     * not given back by a refund: the refund returns the money actually paid.
     */
    public synchronized void spendPoints(Sale sale, int points) {
        if (points <= 0) return;
        int customerId = sale.getCustomerId();
        LoyaltyAccount account = customerId <= 0 ? null : account(customerId);
        if (account == null) throw new IllegalStateException("Only loyalty members can spend points");
        account.redeemPoints(points);
        state.addLoyaltyMovement(new LoyaltyMovement(idGenerator.nextId(Category.LOYALTY_MOVEMENT),
                customerId, sale.getTransactionId(), -points, "Points spent on sale", LocalDateTime.now(clock)));
    }

    /** Awards points once per sale to an enrolled, active customer. Guests earn nothing. */
    public synchronized void awardPoints(Sale sale) {
        int saleId = sale.getTransactionId();
        int customerId = sale.getCustomerId();
        LoyaltyAccount account = customerId <= 0 ? null : account(customerId);
        if (account == null || earnedOnSale(saleId) || !customerManager.findById(customerId).getActive()) {
            return;
        }
        int points = calculateEarnedPoints(sale);
        if (points == 0) {
            return;
        }
        account.addPoints(points);
        state.addLoyaltyMovement(new LoyaltyMovement(idGenerator.nextId(Category.LOYALTY_MOVEMENT),
                customerId, saleId, points, "Points earned on sale", LocalDateTime.now(clock)));
    }

    /**
     * Takes back the points a refunded amount had earned. The customer never loses more
     * than the sale earned in total, nor more than their current balance.
     */
    public synchronized void adjustPointsForReturn(Return refund, Sale sale) {
        if (refund.getOriginalSaleId() != sale.getTransactionId()) {
            throw new IllegalArgumentException("The refund does not belong to this sale");
        }
        int customerId = sale.getCustomerId();
        LoyaltyAccount account = customerId <= 0 ? null : account(customerId);
        if (account == null) {
            return;
        }
        int earned = 0;
        int reversed = 0;
        for (LoyaltyMovement movement : state.getLoyaltyMovements()) {
            if (movement.getCustomerId() != customerId) continue;
            if (movement.getTransactionId() == sale.getTransactionId() && movement.getPointsChange() > 0) {
                earned += movement.getPointsChange();
            } else if (movement.getPointsChange() < 0 && isRefundOf(movement.getTransactionId(), sale)) {
                reversed -= movement.getPointsChange();
            }
        }
        BigDecimal refundedNet = BigDecimal.ZERO;
        for (ReturnItem item : refund.getItems()) {
            refundedNet = refundedNet.add(item.getRefundAmountBeforeTax());
        }
        int points = Math.min(calculateEarnedPointsForSpend(refundedNet), earned - reversed);
        points = Math.min(points, account.getPointsBalance());
        if (points <= 0) {
            return;
        }
        account.redeemPoints(points);
        state.addLoyaltyMovement(new LoyaltyMovement(idGenerator.nextId(Category.LOYALTY_MOVEMENT),
                customerId, refund.getTransactionId(), -points, "Points reversed by refund",
                LocalDateTime.now(clock)));
    }

    private boolean isRefundOf(int transactionId, Sale sale) {
        for (Transaction transaction : state.getTransactions()) {
            if (transaction instanceof Return) {
                Return refund = (Return) transaction;
                if (refund.getTransactionId() == transactionId
                        && refund.getOriginalSaleId() == sale.getTransactionId()) {
                    return true;
                }
            }
        }
        return false;
    }

    private LoyaltyAccount account(int customerId) {
        for (LoyaltyAccount account : state.getLoyaltyAccounts()) {
            if (account.getCustomerId() == customerId) return account;
        }
        return null;
    }
}
