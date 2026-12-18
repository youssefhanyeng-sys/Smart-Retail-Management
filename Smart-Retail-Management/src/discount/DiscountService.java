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

    private record Decision(DiscountPolicy policy, BigDecimal amount, long revision,
                            int approverId, boolean pending) {}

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

    private void record(Order order, DiscountPolicy policy, BigDecimal amount, int approverId) {
        order.recordValidatedDiscount(policy.getPolicyId(), approverId, amount, 0);
        decisions.put(order, new Decision(policy, amount, order.getDiscountRevision(), approverId, false));
    }

    private boolean current(Order order, Decision decision) {
        DiscountPolicy policy = decision.policy();
        return decision.revision() == order.getDiscountRevision()
                && rules.hasPermission(order.getCashierId(), Permission.PROCESS_SALE)
                && rules.findPolicy(policy.getPolicyId()) == policy
                && eligible(order, policy)
                && policy.calculateDiscount(order).compareTo(decision.amount()) == 0;
    }

    public void approveDiscount(Employee approver, Order order) {
        requireDraft(order);
        int id = approver == null ? 0 : rules.authorizedId(approver, Permission.APPROVE_DISCOUNT);
        if (id <= 0 || id == order.getCashierId()) {
            throw new SecurityException("A separate authorized approver is required");
        }
        Decision request = decisions.get(order);
        if (request == null || !request.pending() || !current(order, request)) {
            throw new IllegalStateException("Missing or stale request");
        }
        record(order, request.policy(), request.amount(), id);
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
            return decision == null || decision.revision() != order.getDiscountRevision();
        }
        if (decision == null || decision.pending() || !current(order, decision)) return false;
        if (order.getDiscountPolicyId() != decision.policy().getPolicyId()
                || order.getDiscountAmount().compareTo(decision.amount()) != 0
                || order.getDiscountApproverId() != decision.approverId()
                || order.getRedeemedPoints() != 0) return false;
        if (decision.approverId() == 0) {
            return !requiresApproval(order, decision.policy(), decision.amount());
        }
        return rules.hasPermission(decision.approverId(), Permission.APPROVE_DISCOUNT)
                && order.getApprovedDiscount().compareTo(decision.amount()) == 0;
    }
}
