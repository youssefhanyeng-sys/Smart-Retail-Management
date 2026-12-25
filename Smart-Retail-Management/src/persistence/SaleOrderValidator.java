package persistence;

import order.Order;
import transaction.sale.Sale;

import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Match sales by permanent order ID, independently of daily display numbers. */
final class SaleOrderValidator {

    private SaleOrderValidator() {}

    static boolean validate(Collection<Order> orders, Collection<Sale> sales, Set<Integer> customerIds) {
        Map<Integer, Sale> unmatched = new HashMap<>();
        for (Sale sale : sales) {
            if (unmatched.putIfAbsent(sale.getOrderId(), sale) != null) return false;
        }

        Set<Integer> seen = new HashSet<>();
        for (Order order : orders) {
            int id = order.getOrderId();
            if (!seen.add(id)) return false;
            int customer = order.getCustomerId();
            if (customer != 0 && !customerIds.contains(customer)) return false;

            boolean paid;
            switch (order.getStatus()) {
                case PAID:
                case PREPARING:
                case READY:
                case COMPLETED:
                    paid = true;
                    break;
                case DRAFT:
                case CANCELLED:
                    paid = false;
                    break;
                default:
                    throw new IllegalStateException("Unexpected value: " + (order.getStatus()));
            }
            if (paid != (order.getPaidAt() != null)) return false;
            if (!paid) continue;

            Sale sale = unmatched.remove(id);
            if (sale == null || sale.getCustomerId() != customer
                    || sale.getTotal().compareTo(order.calculateTotal()) != 0
                    || sale.getTaxAmount().compareTo(order.getTaxAmount()) != 0
                    || sale.getDiscount().compareTo(order.calculateDiscount().setScale(2, RoundingMode.HALF_UP)) != 0) {
                return false;
            }
        }
        // Any remaining sale points to a missing, draft or cancelled order.
        return unmatched.isEmpty();
    }

}
