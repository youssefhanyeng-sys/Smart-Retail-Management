package expense_transaction_queries;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

public record FinancialReport(
        LocalDate from,
        LocalDate to,
        BigDecimal salesTotal,
        BigDecimal refundTotal,
        BigDecimal purchaseTotal,
        BigDecimal expenseTotal,
        Map<Expense.Category, BigDecimal> expensesByCategory) {

    public FinancialReport {
        expensesByCategory = Map.copyOf(expensesByCategory);
    }

    public BigDecimal salesAfterRefunds() {
        return salesTotal.subtract(refundTotal);
    }

    public BigDecimal salesAfterRefundsAndExpenses() {
        return salesAfterRefunds().subtract(expenseTotal);
    }
}