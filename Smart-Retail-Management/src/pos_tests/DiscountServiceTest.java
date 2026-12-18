package pos_tests;

import authentication_and_security.Barista;
import authentication_and_security.Cashier;
import authentication_and_security.Employee;
import authentication_and_security.Manager;
import authentication_and_security.Permission;
import discount.*;
import order.*;
import product.UnitProduct;

import java.math.BigDecimal;
import java.time.*;
import java.util.HashMap;
import java.util.Map;

public class DiscountServiceTest {
    private static int passed;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);
    private static final Employee cashier = new Cashier("2", "cashier", "010", "cashier@example.test", "cashier",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee manager = new Manager("1", "manager", "010", "manager@example.test", "manager",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());
    private static final Employee guest = new Barista("5", "guest", "010", "guest@example.test", "guest",
            BigDecimal.ZERO, LocalDate.of(2026, 1, 1), "fixture-value".toCharArray());

    private static class TestRules implements DiscountService.Rules {
        final Map<Integer, DiscountPolicy> policies = new HashMap<>();
        BigDecimal limit = BigDecimal.TEN;
        boolean cashierActive = true;
        boolean managerActive = true;

        public int authorizedId(Employee actor, Permission permission) {
            int id = actor == cashier ? 1 : actor == manager ? 2 : 0;
            return hasPermission(id, permission) ? id : 0;
        }

        public boolean hasPermission(int id, Permission permission) {
            // Cashier also has approval permission to test separation of duties.
            return (id == 1 && cashierActive) || (id == 2 && managerActive);
        }

        public DiscountPolicy findPolicy(int id) { return policies.get(id); }
        public BigDecimal cashierLimit(Order order) { return limit; }
    }

    private static DiscountPolicy policy(int id, DiscountType type, int value, boolean approval) {
        return new DiscountPolicy(id, "Offer", type, BigDecimal.valueOf(value), BigDecimal.ZERO,
                TODAY, TODAY, approval, true);
    }

    private static Order draft() {
        Order order = new Order(51, 51, "Guest", 1, OrderType.DINE_IN, BigDecimal.ZERO);
        order.setTableSessionId(5);
        UnitProduct mug = new UnitProduct("P", "MUG", "Cup", "", "C",
                BigDecimal.valueOf(100), null, "S");
        order.addItem(new OrderItem(1, mug, BigDecimal.ONE, ""));
        return order;
    }

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
        passed++;
        System.out.println("PASS: " + label);
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable action, String label) {
        try {
            action.run();
        } catch (RuntimeException error) {
            if (!type.isInstance(error)) throw error;
            check(true, label);
            return;
        }
        throw new AssertionError(label);
    }

    public static void main(String[] args) {
        passed = 0;
        TestRules rules = new TestRules();
        rules.policies.put(1, policy(1, DiscountType.PERCENTAGE, 10, false));
        rules.policies.put(2, policy(2, DiscountType.FIXED_AMOUNT, 15, false));
        rules.policies.put(3, policy(3, DiscountType.FIXED_AMOUNT, 5, true));
        rules.policies.put(4, policy(4, DiscountType.LOYALTY_REWARD, 1, false));
        Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        DiscountService service = new DiscountService(rules, clock);
        Order order = draft();
        check(service.validateDiscount(order), "Full price draft");
        reject(SecurityException.class, () -> service.applyDiscount(guest, order, 1), "Unauthorized cashier");
        reject(SecurityException.class, () -> service.applyDiscount(manager, order, 1), "Wrong cashier");
        reject(IllegalArgumentException.class, () -> service.applyDiscount(cashier, order, 99), "Unknown policy");
        reject(IllegalArgumentException.class, () -> service.applyDiscount(cashier, order, 4), "Loyalty unavailable");
        check(service.applyDiscount(cashier, order, 1) == DiscountService.Result.APPLIED, "Exact limit");
        check(order.calculateTotal().compareTo(BigDecimal.valueOf(90)) == 0, "Percentage total");
        check(service.validateDiscount(order), "Valid cashier discount");
        rules.limit = BigDecimal.ONE;
        check(!service.validateDiscount(order), "Recheck lower limit");
        rules.limit = BigDecimal.TEN;
        rules.cashierActive = false;
        check(!service.validateDiscount(order), "Revoked cashier");
        rules.cashierActive = true;
        check(service.applyDiscount(cashier, order, 2) == DiscountService.Result.APPROVAL_REQUIRED,
                "Amount above limit");
        check(order.calculateDiscount().signum() == 0, "Pending request clears previous discount");
        check(!service.validateDiscount(order), "Block pending checkout");
        reject(SecurityException.class, () -> service.approveDiscount(guest, order), "No permission");
        reject(SecurityException.class, () -> service.approveDiscount(cashier, order), "No self approval");
        reject(IllegalStateException.class, () -> service.approveDiscount(manager, draft()), "No cross-order approval");
        service.approveDiscount(manager, order);
        check(order.getDiscountApproverId() == 2 && service.validateDiscount(order), "Recorded approval");
        check(order.getApprovedDiscount().compareTo(BigDecimal.valueOf(15)) == 0, "Exact approved amount");
        reject(IllegalStateException.class, () -> service.approveDiscount(manager, order), "Reject replay");
        rules.managerActive = false;
        check(!service.validateDiscount(order), "Recheck revoked manager");
        rules.managerActive = true;
        order.recordValidatedDiscount(2, 2, BigDecimal.valueOf(15), 0);
        check(!service.validateDiscount(order), "Reject direct rewrite of approved fields");
        service.removeDiscount(order);
        check(order.getDiscountApproverId() == 0 && service.validateDiscount(order), "Clear approval");
        check(service.applyDiscount(cashier, order, 3) == DiscountService.Result.APPROVAL_REQUIRED,
                "Explicit approval below limit");
        order.updateQuantity(1, BigDecimal.valueOf(2));
        order.updateQuantity(1, BigDecimal.ONE);
        reject(IllegalStateException.class, () -> service.approveDiscount(manager, order), "Edit then restore quantity");
        service.applyDiscount(cashier, order, 3);
        service.approveDiscount(manager, order);
        order.setCustomerNotes("No lid");
        check(order.getDiscountPolicyId() == 0, "Notes clear approval");
        service.applyDiscount(cashier, order, 3);
        service.approveDiscount(manager, order);
        order.setTableSessionId(7);
        check(order.getDiscountApproverId() == 0, "Table change clears approval");
        service.applyDiscount(cashier, order, 3);
        service.approveDiscount(manager, order);
        rules.policies.put(3, policy(3, DiscountType.FIXED_AMOUNT, 5, true));
        check(!service.validateDiscount(order), "Reject replaced policy even at same price");
        service.applyDiscount(cashier, order, 2);
        rules.policies.get(2).deactivate();
        reject(IllegalStateException.class, () -> service.approveDiscount(manager, order), "Deactivated while pending");
        service.applyDiscount(cashier, order, 1);
        rules.policies.get(1).deactivate();
        check(!service.validateDiscount(order), "Deactivated before checkout");
        service.removeDiscount(order);
        DiscountService tomorrow = new DiscountService(rules, Clock.offset(clock, Duration.ofDays(1)));
        reject(IllegalArgumentException.class, () -> tomorrow.applyDiscount(cashier, order, 3), "Expired policy");
        order.changeStatus(OrderStatus.PAID);
        reject(IllegalStateException.class, () -> service.applyDiscount(cashier, order, 3), "Paid order");
        reject(IllegalStateException.class, () -> service.removeDiscount(order), "Paid removal");
        Order cancelled = draft();
        cancelled.cancel();
        check(!service.validateDiscount(cancelled), "Cancelled checkout");
        System.out.println("ALL " + passed + " DISCOUNT SERVICE TESTS PASSED");
    }
}
