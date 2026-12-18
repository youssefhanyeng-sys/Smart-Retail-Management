package authentication_and_security;

import java.math.BigDecimal;
import java.time.LocalDate;
import persistence.SnapshotWriter;

/** Snapshot boundary only. Keep the verifier out of UI models, reports and logging. */
public record EmployeeRecord(String id, String role, String fullName, String phone, String email,
                             String username, BigDecimal salary, LocalDate hireDate,
                             boolean active, String verifier) {
    public static Employee copyOf(Employee employee) {
        return capture(employee).restore();
    }

    /** Only the final persistence writer can receive a live account's verifier. */
    public static void writeTo(Employee employee, SnapshotWriter writer) {
        writer.writeEmployee(capture(employee));
    }

    private static EmployeeRecord capture(Employee employee) {
        if (!(employee instanceof Owner || employee instanceof Manager
                || employee instanceof Cashier || employee instanceof Barista))
            throw new IllegalArgumentException("Unsupported employee type");
        return employee.storageRecord();
    }

    public Employee restore() {
        return switch (role) {
            case "OWNER" -> new Owner(this);
            case "MANAGER" -> new Manager(this);
            case "CASHIER" -> new Cashier(this);
            case "BARISTA" -> new Barista(this);
            default -> throw new IllegalArgumentException("Unknown staff role");
        };
    }

    @Override public String toString() { return "EmployeeRecord[redacted]"; }
}
