package expense_transaction_queries;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import util.IdGenerator;

public final class ExpenseManager {

    private final IdGenerator idGenerator;
    private final Map<Integer, Expense> expenses = new LinkedHashMap<>();

    public ExpenseManager(IdGenerator idGenerator) {
        this.idGenerator = Objects.requireNonNull(idGenerator, "ID generator is required.");
    }

    public synchronized Expense recordExpense(
            Expense.Category category,
            String description,
            BigDecimal amount,
            LocalDate date,
            int employeeId) {

        if (employeeId <= 0) {
            throw new IllegalArgumentException("Employee ID must be positive.");
        }

        Expense.validateDetails(category, description, amount, date);

        int expenseId = idGenerator.nextId(IdGenerator.Category.EXPENSE);
        Expense expense = new Expense(expenseId, category, description, amount, date, employeeId);
        expenses.put(expenseId, expense);
        return expense;
    }

    public synchronized Optional<Expense> findById(int expenseId) {
        return Optional.ofNullable(expenses.get(expenseId));
    }

    public synchronized List<Expense> listExpenses(LocalDate from, LocalDate to) {
        TransactionManager.validateDateRange(from, to);

        return expenses.values().stream()
                .filter(expense -> !expense.getDate().isBefore(from)
                        && !expense.getDate().isAfter(to))
                .sorted(Comparator.comparing(Expense::getDate)
                        .thenComparingInt(Expense::getExpenseId))
                .toList();
    }
}