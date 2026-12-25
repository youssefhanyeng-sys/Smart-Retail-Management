package authentication_and_security;

import persistence.SnapshotWriter;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Snapshot boundary only. Keep the verifier out of UI models, reports and logging. */
public class EmployeeRecord {
    private final String id;
    private final String role;
    private final String fullName;
    private final String phone;
    private final String email;
    private final String username;
    private final BigDecimal salary;
    private final LocalDate hireDate;
    private final boolean active;
    private final String verifier;

    public EmployeeRecord(String id, String role, String fullName, String phone, String email,
            String username, BigDecimal salary, LocalDate hireDate, boolean active,
            String verifier) {
        this.id = id;
        this.role = role;
        this.fullName = fullName;
        this.phone = phone;
        this.email = email;
        this.username = username;
        this.salary = salary;
        this.hireDate = hireDate;
        this.active = active;
        this.verifier = verifier;
    }

    public String getId() {
        return id;
    }

    public String getRole() {
        return role;
    }

    public String getFullName() {
        return fullName;
    }

    public String getPhone() {
        return phone;
    }

    public String getEmail() {
        return email;
    }

    public String getUsername() {
        return username;
    }

    public BigDecimal getSalary() {
        return salary;
    }

    public LocalDate getHireDate() {
        return hireDate;
    }

    public boolean isActive() {
        return active;
    }

    public String getVerifier() {
        return verifier;
    }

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
        switch (role) {
            case "OWNER":
                return new Owner(this);
            case "MANAGER":
                return new Manager(this);
            case "CASHIER":
                return new Cashier(this);
            case "BARISTA":
                return new Barista(this);
            default:
                throw new IllegalArgumentException("Unknown staff role");
        }
    }

    @Override public String toString() { return "EmployeeRecord[redacted]"; }
}
