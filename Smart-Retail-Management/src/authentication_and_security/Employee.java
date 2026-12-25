package authentication_and_security;

import business_errors.BusinessException.BusinessCode;
import business_errors.BusinessException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

public abstract class Employee {
    private final String employeeId;
    private volatile String username;
    private final LocalDate hireDate;
    private final Password password;
    private String fullName;
    private String phone;
    private String email;
    private volatile BigDecimal salary;
    private volatile boolean active = true;

    protected Employee(String employeeId, String fullName, String phone, String email,
                       String username, BigDecimal salary, LocalDate hireDate, char[] password) {
        this(employeeId, fullName, phone, email, username, salary, hireDate, password, null);
    }

    Employee(EmployeeRecord record) {
        this(record.getId(), record.getFullName(), record.getPhone(), record.getEmail(), record.getUsername(),
                record.getSalary(), record.getHireDate(), null, record);
    }

    private Employee(String employeeId, String fullName, String phone, String email,
                     String username, BigDecimal salary, LocalDate hireDate, char[] password, EmployeeRecord stored) {
        try {
            this.employeeId = BusinessException.validateId(employeeId);
            this.username = normalizeUsername(username);
            this.salary = BusinessException.validateAmount(salary);
            if (hireDate == null) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            this.hireDate = hireDate;
            updateContact(fullName, phone, email);
            this.password = stored == null ? new Password(password) : Password.restore(stored.getVerifier());
            this.active = stored == null || stored.isActive();
        } finally {
            Password.clear(password);
        }
    }

    final synchronized EmployeeRecord storageRecord() {
        return new EmployeeRecord(employeeId, getRole(), fullName, phone, email, username, salary,
                hireDate, active, password.encode());
    }

    static String normalizeUsername(String username) {
        return BusinessException.validateText(username).toLowerCase(Locale.ROOT);
    }

    public String getEmployeeId() { return employeeId; }
    public String getUsername() { return username; }
    public LocalDate getHireDate() { return hireDate; }
    public synchronized String getFullName() { return fullName; }
    public synchronized String getPhone() { return phone; }
    public synchronized String getEmail() { return email; }
    public BigDecimal getSalary() { return salary; }
    public boolean isActive() { return active; }

    public abstract String getRole();
    public abstract boolean hasPermission(Permission permission);

    public boolean verifyPassword(char[] attempt) {
        try {
            return active && password.verifyPassword(attempt);
        } finally {
            Password.clear(attempt);
        }
    }

    String issueRecoveryCode() {
        return password.issueRecoveryCode();
    }

    boolean resetWithRecoveryCode(String code, char[] replacement) {
        return password.resetWithRecoveryCode(code, replacement);
    }

    void changePassword(char[] replacement) {
        password.changePassword(replacement);
    }

    synchronized void updateContact(String name, String phone, String email) {
        String checkedName = BusinessException.validateText(name);
        String checkedPhone = BusinessException.validateText(phone);
        String checkedEmail = BusinessException.validateText(email);
        if (!checkedEmail.matches("[^ @]+@[^ @]+[.][^ @]+")) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.fullName = checkedName;
        this.phone = checkedPhone;
        this.email = checkedEmail;
    }

    void edit(Employee replacement) {
        updateContact(replacement.getFullName(), replacement.getPhone(), replacement.getEmail());
        username = replacement.getUsername();
    }

    void setSalary(BigDecimal salary) {
        this.salary = BusinessException.validateAmount(salary);
    }

    void deactivate() {
        active = false;
    }
}
