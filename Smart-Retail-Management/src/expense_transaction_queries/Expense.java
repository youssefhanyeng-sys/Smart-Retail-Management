package expense_transaction_queries;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

public final class Expense {

    public enum Category {
        RENT,
        UTILITIES,
        WAGES,
        MAINTENANCE,
        CLEANING,
        MARKETING,
        OTHER
    }

    private final int expenseId;
    private final Category category;
    private final String description;
    private final BigDecimal amount;
    private final LocalDate date;
    private final int employeeId;

    Expense(
            int expenseId,
            Category category,
            String description,
            BigDecimal amount,
            LocalDate date,
            int employeeId) {

        if (expenseId <= 0 || employeeId <= 0) {
            throw new IllegalArgumentException("Expense and employee IDs must be positive.");
        }

        validateDetails(category, description, amount, date);

        this.expenseId = expenseId;
        this.category = category;
        this.description = description.strip();
        this.amount = amount.setScale(2, RoundingMode.UNNECESSARY);
        this.date = date;
        this.employeeId = employeeId;
    }

    static void validateDetails(
            Category category, String description, BigDecimal amount, LocalDate date) {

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

    public int getExpenseId() {
        return expenseId;
    }

    public Category getCategory() {
        return category;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public LocalDate getDate() {
        return date;
    }

    public int getEmployeeId() {
        return employeeId;
    }
}
