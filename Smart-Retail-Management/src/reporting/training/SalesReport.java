package reporting.training;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

import static java.math.BigDecimal.ZERO;

/** Immutable snapshot. Sales exclude tax, collections include it. */
public record SalesReport(LocalDate from, LocalDate to, Totals totals,
                          Map<LocalDate, Totals> daily, Map<String, Totals> payments,
                          Map<Integer, Product> products) {
    public SalesReport {
        daily = Collections.unmodifiableMap(new TreeMap<>(daily));
        payments = Collections.unmodifiableMap(new TreeMap<>(payments));
        products = Collections.unmodifiableMap(new TreeMap<>(products));
    }

    public record Product(String name, BigDecimal units, BigDecimal revenue) {
        Product plus(Product other) {
            return new Product(name, units.add(other.units), revenue.add(other.revenue));
        }
    }

    public record Totals(int orders, int returns, BigDecimal gross, BigDecimal discounts,
                         BigDecimal refunds, BigDecimal tax, BigDecimal reversedTax, BigDecimal cost) {
        static final Totals EMPTY = new Totals(0, 0, ZERO, ZERO, ZERO, ZERO, ZERO, ZERO);

        Totals plus(Totals other) {
            return new Totals(orders + other.orders, returns + other.returns, gross.add(other.gross),
                    discounts.add(other.discounts), refunds.add(other.refunds), tax.add(other.tax),
                    reversedTax.add(other.reversedTax), cost.add(other.cost));
        }

        public BigDecimal netSales() { return gross.subtract(discounts).subtract(refunds); }
        public BigDecimal grossProfit() { return netSales().subtract(cost); }
        public BigDecimal netTax() { return tax.subtract(reversedTax); }
        public BigDecimal collected() { return gross.subtract(discounts).add(tax); }
        public BigDecimal refunded() { return refunds.add(reversedTax); }
        public BigDecimal netCollected() { return collected().subtract(refunded()); }
    }
}
