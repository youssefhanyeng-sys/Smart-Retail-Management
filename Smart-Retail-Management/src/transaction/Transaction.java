
package transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public abstract class Transaction {

    private final int transactionId;
    private final int employeeId;
    private final LocalDateTime timestamp;

    protected Transaction(
            int transactionId,
            int employeeId,
            LocalDateTime timestamp
    ) {

        if (transactionId <= 0) {
            throw new IllegalArgumentException("Invalid transaction ID");
        }

        if (employeeId <= 0) {
            throw new IllegalArgumentException("Invalid employee ID");
        }

        if (timestamp == null) {
            throw new IllegalArgumentException("Invalid timestamp");
        }

        this.transactionId = transactionId;
        this.employeeId = employeeId;
        this.timestamp = timestamp;
    }

    public int getTransactionId() {
        return transactionId;
    }

    public int getEmployeeId() {
        return employeeId;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public abstract BigDecimal getTotal();

    public abstract String getTransactionType();
}
