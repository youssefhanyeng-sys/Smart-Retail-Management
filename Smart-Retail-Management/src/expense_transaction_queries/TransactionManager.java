package expense_transaction_queries;

import persistence.AppState;
import transaction.Transaction;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

public final class TransactionManager {

    private final AppState state;

    public TransactionManager(AppState state) {
        this.state = Objects.requireNonNull(state, "Shop state is required.");
    }

    /** The transaction with this ID, or null when there is none. */
    public Transaction findById(int transactionId) {
        for (Transaction transaction : state.getTransactions()) {
            if (transaction.getTransactionId() == transactionId) {
                return transaction;
            }
        }
        return null;
    }

    /** Every saved transaction, in the order they were recorded. */
    public List<Transaction> listAll() {
        return state.getTransactions();
    }

    public List<Transaction> listTransactions(LocalDate from, LocalDate to) {
        validateDateRange(from, to);

        List<Transaction> found = new ArrayList<>();
        for (Transaction transaction : state.getTransactions()) {
            LocalDate date = transaction.getTimestamp().toLocalDate();
            if (!date.isBefore(from) && !date.isAfter(to)) {
                found.add(transaction);
            }
        }
        found.sort(new Comparator<Transaction>() {
            @Override
            public int compare(Transaction first, Transaction second) {
                int result = first.getTimestamp().compareTo(second.getTimestamp());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(first.getTransactionId(), second.getTransactionId());
            }
        });
        return Collections.unmodifiableList(found);
    }

    public List<Transaction> listTransactionsByType(
            LocalDate from, LocalDate to, String type) {

        if (type == null || type.isBlank()) {
            throw new IllegalArgumentException("Transaction type is required.");
        }

        List<Transaction> result = new ArrayList<>();
        for (Transaction transaction : listTransactions(from, to)) {
            if (type.strip().equalsIgnoreCase(
                        transaction.getTransactionType())) {
                result.add(transaction);
            }
        }
        return Collections.unmodifiableList(result);
    }

    static void validateDateRange(LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to)) {
            throw new IllegalArgumentException("Enter a valid start and end date.");
        }
    }
}