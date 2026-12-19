package expense_transaction_queries;

import transaction.Transaction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * An operating expense such as rent or wages. It is a {@link Transaction}, so it is
 * saved with sales, purchases and refunds and shows in the same history.
 */
public final class Expense extends Transaction {
    public enum Category {
        RENT,
        UTILITIES,
        WAGES,
        MAINTENANCE,
        CLEANING,
        MARKETING,
        OTHER
    }

    private final Category category;
    private final String description;
    private final BigDecimal amount;
    private final LocalDate date;
    private final String paymentReference;

    public Expense(int transactionId, int employeeId, LocalDateTime recordedAt, Category category,
                   String description, BigDecimal amount, LocalDate date, String paymentReference) {
        super(transactionId, employeeId, recordedAt);
        validateDetails(category, description, amount, date);
        this.category = category;
        this.description = description.strip();
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.date = date;
        this.paymentReference = paymentReference == null ? "" : paymentReference.strip();
    }

    static void validateDetails(Category category, String description, BigDecimal amount, LocalDate date) {
        if (category == null || date == null) {
            throw new IllegalArgumentException("Expense category and date are required.");
        }
        if (description == null || description.isBlank()) {
            throw new IllegalArgumentException("Expense description is required.");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Expense amount must be greater than zero.");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("Enter an amount with up to two decimal places.");
        }
    }

    @Override
    public BigDecimal getTotal() {
        return amount;
    }

    @Override
    public String getTransactionType() {
        return "EXPENSE";
    }

    public Category getCategory() { return category; }
    public String getDescription() { return description; }
    public BigDecimal getAmount() { return amount; }
    /** The day the expense belongs to, which can differ from when it was recorded. */
    public LocalDate getDate() { return date; }
    public String getPaymentReference() { return paymentReference; }
}
