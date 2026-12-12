package transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public abstract class Transaction {

    private final String transactionId;
    private final String employeeId;
    private final LocalDateTime timestamp;
    private final String notes;

    protected Transaction(String transactionId, String employeeId, LocalDateTime timestamp,String notes) {

        if (transactionId == null || transactionId.isBlank()) {
            throw new IllegalArgumentException("Invalid transaction ID");
        }

        if (employeeId == null || employeeId.isBlank()) {
            throw new IllegalArgumentException("Invalid employee ID");
        }

        if (timestamp == null) {
            throw new IllegalArgumentException("Invalid timestamp");
        }

        this.transactionId = transactionId;
        this.employeeId = employeeId;
        this.timestamp = timestamp;
        this.notes = notes == null ? "" : notes;
    }

    public String getTransactionId() {
        return transactionId;
    }

    public String getEmployeeId() {
        return employeeId;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public String getNotes() {
        return notes;
    }

    public abstract BigDecimal getTotal();

    public abstract String getTransactionType();
}
