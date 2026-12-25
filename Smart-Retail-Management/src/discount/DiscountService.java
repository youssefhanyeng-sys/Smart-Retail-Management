package discount;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import order.Order;
import order.OrderStatus;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;

/** One service per in-memory POS state. Revalidate immediately before payment. */
public final class DiscountService {
    public interface Rules {
        // Resolve the current active account. Return zero if the actor is unauthorized.
        int authorizedId(Employee actor, Permission permission);
        boolean hasPermission(int employeeId, Permission permission);
        DiscountPolicy findPolicy(int policyId);
        // Maximum discount amount in the same currency as the order subtotal.
        BigDecimal cashierLimit(Order order);
    }

    public enum Result { APPLIED, APPROVAL_REQUIRED }

    private static class Decision {
        private final DiscountPolicy policy;
        private final BigDecimal amount;
        private final long revision;
        private final int approverId;
        private final boolean pending;
        private final int points;

        private Decision(DiscountPolicy policy, BigDecimal amount, long revision, int approverId,
                boolean pending, int points) {
            this.policy = policy;
            this.amount = amount;
            this.revision = revision;
            this.approverId = approverId;
            this.pending = pending;
            this.points = points;
        }

        public DiscountPolicy getPolicy() {
            return policy;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public long getRevision() {
            return revision;
        }

        public int getApproverId() {
            return approverId;
        }

        public boolean isPending() {
            return pending;
        }

        public int getPoints() {
            return points;
        }

        Decision(DiscountPolicy policy, BigDecimal amount, long revision, int approverId, boolean pending) {
            this(policy, amount, revision, approverId, pending, 0);
        }
    }

    private final Rules rules;
    private final Clock clock;
    // Order has identity equality. A different order with the same numeric ID cannot reuse approval.
    private final Map<Order, Decision> decisions = new WeakHashMap<>();

    public DiscountService(Rules rules, Clock clock) {
        this.rules = Objects.requireNonNull(rules);
        this.clock = Objects.requireNonNull(clock);
    }

    private void requireDraft(Order order) {
        if (order == null) throw new IllegalArgumentException("Order required");
        if (order.getStatus() != OrderStatus.DRAFT) {
            throw new IllegalStateException("Only draft orders can change discounts");
        }
    }

    private boolean eligible(Order order, DiscountPolicy policy) {
        return policy != null && policy.getType() != DiscountType.LOYALTY_REWARD
                && order.calculateSubtotal().signum() > 0
                && policy.isApplicable(order, LocalDate.now(clock));
    }

    private boolean requiresApproval(Order order, DiscountPolicy policy, BigDecimal amount) {
        BigDecimal limit = rules.cashierLimit(order);
        if (limit == null || limit.signum() < 0) {
            throw new IllegalStateException("Invalid cashier limit");
        }
        return policy.isRequiresApproval() || amount.compareTo(limit) > 0;
    }

    public Result applyDiscount(Employee actor, Order order, int policyId) {
        requireDraft(order);
        if (actor == null || rules.authorizedId(actor, Permission.PROCESS_SALE) != order.getCashierId()) {
            throw new SecurityException("Only the active order cashier can request a discount");
        }
        if (policyId <= 0) throw new IllegalArgumentException("Invalid policy ID");
        DiscountPolicy policy = rules.findPolicy(policyId);
        if (!eligible(order, policy) || policy.getPolicyId() != policyId) {
            throw new IllegalArgumentException("Policy unavailable for this order");
        }
        BigDecimal amount = policy.calculateDiscount(order);
        if (requiresApproval(order, policy, amount)) {
            // Replace any earlier discount. A pending request cannot lower the bill.
            order.removeDiscount();
            decisions.put(order, new Decision(policy, amount, order.getDiscountRevision(), 0, true));
            return Result.APPROVAL_REQUIRED;
        }
        record(order, policy, amount, 0);
        return Result.APPLIED;
    }

    /**
     * Spends a registered customer's loyalty points as money off: each point is worth the
     * LOYALTY_REWARD policy's value. It replaces any other discount (one discount per order),
     * needs no manager because the customer pays with their own points, and can never take
     * more than the subtotal. {@code balance} is the customer's current points balance.
     */
    public void redeemPoints(Employee actor, Order order, int policyId, int points, int balance) {
        requireDraft(order);
        if (actor == null || rules.authorizedId(actor, Permission.PROCESS_SALE) != order.getCashierId()) {
            throw new SecurityException("Only the active order cashier can redeem points");
        }
        DiscountPolicy policy = rules.findPolicy(policyId);
        if (policy == null || policy.getPolicyId() != policyId || policy.getType() != DiscountType.LOYALTY_REWARD
                || !policy.isApplicable(order, LocalDate.now(clock), order.getCustomerId() > 0)) {
            throw new IllegalArgumentException("Points cannot be used on this order");
        }
        if (points <= 0) throw new IllegalArgumentException("Enter how many points to use");
        if (points > balance) throw new IllegalArgumentException("The customer has only " + balance + " points");
        BigDecimal amount = pointsValue(policy, points);
        BigDecimal subtotal = order.calculateSubtotal();
        if (amount.compareTo(subtotal) > 0) {
            int most = subtotal.divideToIntegralValue(policy.getDiscountValue()).intValue();
            throw new IllegalArgumentException("At most " + most + " points can be used on this order");
        }
        order.recordValidatedDiscount(policyId, 0, amount, points);
        decisions.put(order, new Decision(policy, amount, order.getDiscountRevision(), 0, false, points));
    }

    private static BigDecimal pointsValue(DiscountPolicy policy, int points) {
        return policy.getDiscountValue().multiply(BigDecimal.valueOf(points));
    }

    private boolean currentRedemption(Order order, Decision decision) {
        DiscountPolicy policy = decision.getPolicy();
        return decision.getRevision() == order.getDiscountRevision()
                && rules.hasPermission(order.getCashierId(), Permission.PROCESS_SALE)
                && rules.findPolicy(policy.getPolicyId()) == policy
                && policy.isApplicable(order, LocalDate.now(clock), order.getCustomerId() > 0)
                && order.getDiscountPolicyId() == policy.getPolicyId()
                && order.getRedeemedPoints() == decision.getPoints()
                && order.getDiscountAmount().compareTo(decision.getAmount()) == 0
                && pointsValue(policy, decision.getPoints()).compareTo(decision.getAmount()) == 0
                && decision.getAmount().compareTo(order.calculateSubtotal()) <= 0;
    }

    private void record(Order order, DiscountPolicy policy, BigDecimal amount, int approverId) {
        order.recordValidatedDiscount(policy.getPolicyId(), approverId, amount, 0);
        decisions.put(order, new Decision(policy, amount, order.getDiscountRevision(), approverId, false));
    }

    private boolean current(Order order, Decision decision) {
        DiscountPolicy policy = decision.getPolicy();
        return decision.getRevision() == order.getDiscountRevision()
                && rules.hasPermission(order.getCashierId(), Permission.PROCESS_SALE)
                && rules.findPolicy(policy.getPolicyId()) == policy
                && eligible(order, policy)
                && policy.calculateDiscount(order).compareTo(decision.getAmount()) == 0;
    }

    public void approveDiscount(Employee approver, Order order) {
        requireDraft(order);
        int id = approver == null ? 0 : rules.authorizedId(approver, Permission.APPROVE_DISCOUNT);
        if (id <= 0 || id == order.getCashierId()) {
            throw new SecurityException("A separate authorized approver is required");
        }
        Decision request = decisions.get(order);
        if (request == null || !request.isPending() || !current(order, request)) {
            throw new IllegalStateException("Missing or stale request");
        }
        record(order, request.getPolicy(), request.getAmount(), id);
    }

    public void removeDiscount(Order order) {
        requireDraft(order);
        order.removeDiscount();
        decisions.remove(order);
    }

    public boolean validateDiscount(Order order) {
        if (order == null || order.getStatus() != OrderStatus.DRAFT) return false;
        Decision decision = decisions.get(order);
        if (order.getDiscountPolicyId() == 0) {
            // An edit clears the request. The draft may then proceed at full price.
            return decision == null || decision.getRevision() != order.getDiscountRevision();
        }
        if (decision != null && decision.getPoints() > 0) return currentRedemption(order, decision);
        if (decision == null || decision.isPending() || !current(order, decision)) return false;
        if (order.getDiscountPolicyId() != decision.getPolicy().getPolicyId()
                || order.getDiscountAmount().compareTo(decision.getAmount()) != 0
                || order.getDiscountApproverId() != decision.getApproverId()
                || order.getRedeemedPoints() != 0) return false;
        if (decision.getApproverId() == 0) {
            return !requiresApproval(order, decision.getPolicy(), decision.getAmount());
        }
        return rules.hasPermission(decision.getApproverId(), Permission.APPROVE_DISCOUNT)
                && order.getApprovedDiscount().compareTo(decision.getAmount()) == 0;
    }
}
