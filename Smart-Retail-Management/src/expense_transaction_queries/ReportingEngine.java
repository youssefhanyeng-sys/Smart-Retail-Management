package expense_transaction_queries;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import transaction.Transaction;

public final class ReportingEngine {

    private final TransactionManager transactions;
    private final ExpenseManager expenses;

    public ReportingEngine(TransactionManager transactions, ExpenseManager expenses) {
        this.transactions = Objects.requireNonNull(transactions, "Transaction manager is required.");
        this.expenses = Objects.requireNonNull(expenses, "Expense manager is required.");
    }

    public FinancialReport generate(LocalDate from, LocalDate to) {
        BigDecimal salesTotal = BigDecimal.ZERO;
        BigDecimal refundTotal = BigDecimal.ZERO;
        BigDecimal purchaseTotal = BigDecimal.ZERO;

        for (Transaction transaction : transactions.listTransactions(from, to)) {
            switch (transaction.getTransactionType()) {
                case "SALE" -> salesTotal = salesTotal.add(transaction.getTotal());
                case "RETURN" -> refundTotal = refundTotal.add(transaction.getTotal());
                case "PURCHASE" -> purchaseTotal = purchaseTotal.add(transaction.getTotal());
            }
        }

        BigDecimal expenseTotal = BigDecimal.ZERO;
        Map<Expense.Category, BigDecimal> byCategory = new EnumMap<>(Expense.Category.class);

        for (Expense expense : expenses.listExpenses(from, to)) {
            expenseTotal = expenseTotal.add(expense.getAmount());
            byCategory.merge(expense.getCategory(), expense.getAmount(), BigDecimal::add);
        }

        return new FinancialReport(
                from, to, salesTotal, refundTotal, purchaseTotal, expenseTotal, byCategory
        );
    }
}