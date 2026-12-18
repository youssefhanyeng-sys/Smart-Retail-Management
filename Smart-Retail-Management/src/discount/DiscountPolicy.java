package discount;

import order.Order;
import order.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDate;

public class DiscountPolicy {

    private final String policyId;
    private final String name;
    private final DiscountType type;
    private final BigDecimal discountValue;
    private final BigDecimal minimumOrder;
    private final LocalDate validFrom;
    private final LocalDate validTo;
    private final boolean requiresApproval;
    private boolean active;

    public DiscountPolicy(String policyId,
                          String name,
                          DiscountType type,
                          BigDecimal discountValue,
                          BigDecimal minimumOrder,
                          LocalDate validFrom,
                          LocalDate validTo,
                          boolean requiresApproval,
                          boolean active) {

        if (policyId == null || policyId.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid policy ID");
        }

        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException(
                    "Invalid policy name");
        }

        if (type == null) {
            throw new IllegalArgumentException(
                    "Invalid discount type");
        }

        if (discountValue == null ||
                discountValue.signum() < 0) {
            throw new IllegalArgumentException(
                    "Invalid discount value");
        }

        if (type == DiscountType.PERCENTAGE &&
                discountValue.compareTo(
                        new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException(
                    "Percentage cannot exceed 100");
        }

        if (minimumOrder == null ||
                minimumOrder.signum() < 0) {
            throw new IllegalArgumentException(
                    "Invalid minimum order");
        }

        if (validFrom == null || validTo == null ||
                validTo.isBefore(validFrom)) {
            throw new IllegalArgumentException(
                    "Invalid validity period");
        }

        this.policyId = policyId;
        this.name = name;
        this.type = type;
        this.discountValue = discountValue;
        this.minimumOrder = minimumOrder;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.requiresApproval = requiresApproval;
        this.active = active;
    }

    // Check eligibility using an Order object

    public boolean isApplicable(
            Order order,
            LocalDate today) {

        return isApplicable(order, today, false);
    }

    // Eligibility with externally validated customer

    public boolean isApplicable(
            Order order,
            LocalDate today,
            boolean hasValidCustomer) {

        if (order == null || today == null) {
            throw new IllegalArgumentException(
                    "Order and date are required");
        }

        if (order.getStatus() != OrderStatus.DRAFT) {
            return false;
        }

        boolean validCustomer =
                hasValidCustomer &&
                        order.getCustomerId() != null &&
                        !order.getCustomerId().isBlank();

        return isApplicableToSubtotal(
                order.calculateSubtotal(),
                today,
                validCustomer
        );
    }

    // Calculate discount using an Order object

    public BigDecimal calculateDiscount(Order order) {

        if (order == null) {
            throw new IllegalArgumentException(
                    "Order is required");
        }

        return calculateDiscountForSubtotal(
                order.calculateSubtotal()
        );
    }

    public boolean isApplicableToSubtotal(
            BigDecimal subtotal,
            LocalDate today,
            boolean hasValidCustomer) {

        if (subtotal == null || subtotal.signum() < 0 ||
                today == null) {
            throw new IllegalArgumentException(
                    "Invalid applicability information");
        }

        if (!active) {
            return false;
        }

        if (today.isBefore(validFrom) ||
                today.isAfter(validTo)) {
            return false;
        }

        if (subtotal.compareTo(minimumOrder) < 0) {
            return false;
        }

        if (type == DiscountType.LOYALTY_REWARD &&
                !hasValidCustomer) {
            return false;
        }

        return true;
    }

    public BigDecimal calculateDiscountForSubtotal(
            BigDecimal subtotal) {

        if (subtotal == null || subtotal.signum() < 0) {
            throw new IllegalArgumentException(
                    "Invalid subtotal");
        }

        BigDecimal discount;

        switch (type) {

            case PERCENTAGE:
                discount = subtotal.multiply(discountValue)
                        .divide(new BigDecimal("100"));
                break;

            case FIXED_AMOUNT:
                discount = discountValue;
                break;

            case LOYALTY_REWARD:
                throw new IllegalStateException(
                        "Loyalty reward requires integration");

            default:
                throw new IllegalStateException(
                        "Unsupported discount type");
        }

        return discount.max(BigDecimal.ZERO)
                .min(subtotal);
    }

    public void deactivate() {
        this.active = false;
    }

    public String getPolicyId() {
        return policyId;
    }

    public String getName() {
        return name;
    }

    public DiscountType getType() {
        return type;
    }

    public BigDecimal getDiscountValue() {
        return discountValue;
    }

    public BigDecimal getMinimumOrder() {
        return minimumOrder;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public boolean isRequiresApproval() {
        return requiresApproval;
    }

    public boolean isActive() {
        return active;
    }
}