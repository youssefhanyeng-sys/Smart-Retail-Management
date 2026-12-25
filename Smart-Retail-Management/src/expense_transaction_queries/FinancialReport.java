package expense_transaction_queries;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Profit and loss for a date range, both ends included. All amounts are before tax
 * except {@code taxCollected} and the money-in-the-till figures in {@code takingsByMethod}.
 *
 * <pre>
 * net sales        = gross sales - discounts - refunds
 * gross profit     = net sales - cost of goods sold
 * operating profit = gross profit - waste and stock corrections - operating expenses
 * </pre>
 *
 * Stock bought from suppliers is not an expense here: it becomes cost of goods sold
 * only when it is sold, or waste when it is thrown away. {@code purchases} shows what
 * was spent on deliveries in the period.
 */
public class FinancialReport {
    private final LocalDate from;
    private final LocalDate to;
    private final int salesCount;
    private final BigDecimal grossSales;
    private final BigDecimal discounts;
    private final int refundCount;
    private final BigDecimal refunds;
    private final BigDecimal taxCollected;
    private final BigDecimal costOfGoodsSold;
    private final BigDecimal wasteAndCorrections;
    private final BigDecimal expenseTotal;
    private final Map<Expense.Category, BigDecimal> expensesByCategory;
    private final BigDecimal purchases;
    private final BigDecimal purchasesPaid;
    private final Map<String, BigDecimal> takingsByMethod;
    private final List<ProductLine> topProducts;

    public FinancialReport(LocalDate from, LocalDate to, int salesCount, BigDecimal grossSales,
            BigDecimal discounts, int refundCount, BigDecimal refunds,
            BigDecimal taxCollected, BigDecimal costOfGoodsSold,
            BigDecimal wasteAndCorrections, BigDecimal expenseTotal,
            Map<Expense.Category, BigDecimal> expensesByCategory, BigDecimal purchases,
            BigDecimal purchasesPaid, Map<String, BigDecimal> takingsByMethod,
            List<ProductLine> topProducts) {
        this.from = from;
        this.to = to;
        this.salesCount = salesCount;
        this.grossSales = grossSales;
        this.discounts = discounts;
        this.refundCount = refundCount;
        this.refunds = refunds;
        this.taxCollected = taxCollected;
        this.costOfGoodsSold = costOfGoodsSold;
        this.wasteAndCorrections = wasteAndCorrections;
        this.expenseTotal = expenseTotal;
        this.expensesByCategory = Map.copyOf(expensesByCategory);
        this.purchases = purchases;
        this.purchasesPaid = purchasesPaid;
        this.takingsByMethod = Map.copyOf(takingsByMethod);
        this.topProducts = List.copyOf(topProducts);
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public int getSalesCount() {
        return salesCount;
    }

    public BigDecimal getGrossSales() {
        return grossSales;
    }

    public BigDecimal getDiscounts() {
        return discounts;
    }

    public int getRefundCount() {
        return refundCount;
    }

    public BigDecimal getRefunds() {
        return refunds;
    }

    public BigDecimal getTaxCollected() {
        return taxCollected;
    }

    public BigDecimal getCostOfGoodsSold() {
        return costOfGoodsSold;
    }

    public BigDecimal getWasteAndCorrections() {
        return wasteAndCorrections;
    }

    public BigDecimal getExpenseTotal() {
        return expenseTotal;
    }

    public Map<Expense.Category, BigDecimal> getExpensesByCategory() {
        return expensesByCategory;
    }

    public BigDecimal getPurchases() {
        return purchases;
    }

    public BigDecimal getPurchasesPaid() {
        return purchasesPaid;
    }

    public Map<String, BigDecimal> getTakingsByMethod() {
        return takingsByMethod;
    }

    public List<ProductLine> getTopProducts() {
        return topProducts;
    }

    /** One product's sales in the period, after discounts and refunds are not deducted. */
    public static class ProductLine {
        private final String product;
        private final BigDecimal quantity;
        private final BigDecimal revenue;

        public ProductLine(String product, BigDecimal quantity, BigDecimal revenue) {
            this.product = product;
            this.quantity = quantity;
            this.revenue = revenue;
        }

        public String getProduct() {
            return product;
        }

        public BigDecimal getQuantity() {
            return quantity;
        }

        public BigDecimal getRevenue() {
            return revenue;
        }
    }

    public BigDecimal netSales() {
        return grossSales.subtract(discounts).subtract(refunds);
    }

    public BigDecimal grossProfit() {
        return netSales().subtract(costOfGoodsSold);
    }

    public BigDecimal operatingProfit() {
        return grossProfit().subtract(wasteAndCorrections).subtract(expenseTotal);
    }

    /** Gross profit as a percentage of net sales, or zero when nothing was sold. */
    public BigDecimal grossMarginPercent() {
        if (netSales().signum() == 0) return BigDecimal.ZERO.setScale(1);
        return grossProfit().multiply(BigDecimal.valueOf(100)).divide(netSales(), 1, RoundingMode.HALF_UP);
    }

    /** Average paid sale before tax, or zero when nothing was sold. */
    public BigDecimal averageSale() {
        if (salesCount == 0) return BigDecimal.ZERO.setScale(2);
        return grossSales.subtract(discounts).divide(BigDecimal.valueOf(salesCount), 2, RoundingMode.HALF_UP);
    }

    /** Plain-text statement for the console, the GUI and printing. */
    public String format(String currency) {
        StringBuilder text = new StringBuilder();
        text.append("Profit and loss ").append(from).append(" to ").append(to).append('\n');
        text.append("--------------------------------\n");
        row(text, "Gross sales (" + salesCount + " sales)", grossSales, currency);
        row(text, "Discounts", discounts.negate(), currency);
        row(text, "Refunds (" + refundCount + ")", refunds.negate(), currency);
        row(text, "Net sales", netSales(), currency);
        row(text, "Cost of goods sold", costOfGoodsSold.negate(), currency);
        row(text, "Gross profit (" + grossMarginPercent().toPlainString() + "%)", grossProfit(), currency);
        row(text, "Waste and stock corrections", wasteAndCorrections.negate(), currency);
        row(text, "Operating expenses", expenseTotal.negate(), currency);
        for (Map.Entry<Expense.Category, BigDecimal> entry : new java.util.TreeMap<>(expensesByCategory).entrySet())
            row(text, "  " + entry.getKey().name().charAt(0) + entry.getKey().name().substring(1).toLowerCase(),
                    entry.getValue().negate(), currency);
        row(text, "Operating profit", operatingProfit(), currency);
        text.append("--------------------------------\n");
        row(text, "Tax collected (owed)", taxCollected, currency);
        row(text, "Average sale", averageSale(), currency);
        row(text, "Stock delivered", purchases, currency);
        row(text, "Paid to suppliers", purchasesPaid, currency);
        for (Map.Entry<String, BigDecimal> entry : new java.util.TreeMap<>(takingsByMethod).entrySet())
            row(text, "Takings by " + entry.getKey().toLowerCase().replace('_', ' '), entry.getValue(), currency);
        if (!topProducts.isEmpty()) {
            text.append("Best sellers\n");
            for (ProductLine line : topProducts)
                text.append(String.format("  %s x %s | %s %s%n", line.getQuantity().stripTrailingZeros().toPlainString(),
                        line.getProduct(), money(line.getRevenue()), currency));
        }
        return text.toString();
    }

    private static void row(StringBuilder text, String label, BigDecimal amount, String currency) {
        text.append(String.format("%-32s %12s %s%n", label, money(amount), currency));
    }

    private static String money(BigDecimal amount) {
        return amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
