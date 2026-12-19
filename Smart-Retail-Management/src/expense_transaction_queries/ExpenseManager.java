package expense_transaction_queries;

import authentication_and_security.Employee;
import authentication_and_security.Permission;
import persistence.AppState;
import transaction.Transaction;
import util.IdGenerator;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/** Records and lists operating expenses. The shop's AppState is the only place they are kept. */
public final class ExpenseManager {
    private final AppState state;
    private final IdGenerator ids;
    private final Clock clock;

    public ExpenseManager(AppState state, IdGenerator ids, Clock clock) {
        this.state = Objects.requireNonNull(state, "Shop state is required.");
        this.ids = Objects.requireNonNull(ids, "ID generator is required.");
        this.clock = Objects.requireNonNull(clock, "Clock is required.");
    }

    public Expense recordExpense(Employee actor, Expense.Category category, String description,
                                 BigDecimal amount, LocalDate date, String paymentReference) {
        if (actor == null || !actor.hasPermission(Permission.MANAGE_EXPENSES)) {
            throw new SecurityException("Only an owner or manager can record expenses.");
        }
        if (date != null && date.isAfter(LocalDate.now(clock))) {
            throw new IllegalArgumentException("An expense date cannot be in the future.");
        }
        Expense.validateDetails(category, description, amount, date);
        Expense expense = new Expense(ids.nextId(IdGenerator.Category.TRANSACTION),
                Integer.parseInt(actor.getEmployeeId()), LocalDateTime.now(clock), category,
                description, amount, date, paymentReference);
        state.addTransaction(expense);
        return expense;
    }

    public Expense findById(int transactionId) {
        return all().stream().filter(e -> e.getTransactionId() == transactionId).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No expense " + transactionId + "."));
    }

    /** Expenses dated within the range, both ends included, oldest first. */
    public List<Expense> listExpenses(LocalDate from, LocalDate to) {
        TransactionManager.validateDateRange(from, to);
        return all().stream()
                .filter(e -> !e.getDate().isBefore(from) && !e.getDate().isAfter(to))
                .sorted(Comparator.comparing(Expense::getDate).thenComparingInt(Transaction::getTransactionId))
                .toList();
    }

    public BigDecimal getTotalExpenses(LocalDate from, LocalDate to) {
        return listExpenses(from, to).stream().map(Expense::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private List<Expense> all() {
        return state.getTransactions().stream()
                .filter(Expense.class::isInstance).map(Expense.class::cast).toList();
    }
}
