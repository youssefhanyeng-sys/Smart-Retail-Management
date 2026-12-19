package expense_transaction_queries;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import transaction.Transaction;

public final class TransactionManager {

    private final Supplier<List<Transaction>> history;

    public TransactionManager(Supplier<List<Transaction>> history) {
        this.history = Objects.requireNonNull(history, "Transaction history is required.");
    }

    public Optional<Transaction> findById(int transactionId) {
        return history.get().stream()
                .filter(transaction -> transaction.getTransactionId() == transactionId)
                .findFirst();
    }

    /** Every saved transaction, in the order they were recorded. */
    public List<Transaction> listAll() {
        return List.copyOf(history.get());
    }

    public List<Transaction> listTransactions(LocalDate from, LocalDate to) {
        validateDateRange(from, to);

        return history.get().stream()
                .filter(transaction -> {
                    LocalDate date = transaction.getTimestamp().toLocalDate();
                    return !date.isBefore(from) && !date.isAfter(to);
                })
                .sorted(Comparator.comparing(Transaction::getTimestamp)
                        .thenComparingInt(Transaction::getTransactionId))
                .toList();
    }

    public List<Transaction> listTransactionsByType(
            LocalDate from, LocalDate to, String type) {

        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Transaction type is required.");
        }

        return listTransactions(from, to).stream()
                .filter(transaction -> type.strip().equalsIgnoreCase(
                        transaction.getTransactionType()))
                .toList();
    }

    static void validateDateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("Enter a valid start and end date.");
        }
    }
}