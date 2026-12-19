package store;

import authentication_and_security.Employee;
import authentication_and_security.Permission;

import java.util.Objects;

/**
 * A signed-in employee at one till. It only remembers who signed in. Every
 * store operation looks the account up again in the saved data, so a
 * deactivated account or a changed role takes effect at once.
 */
public final class StaffSession {
    private final String employeeId;
    private final String username;
    private final String fullName;
    private final String role;
    private final Employee account;

    StaffSession(Employee employee) {
        account = Objects.requireNonNull(employee);
        employeeId = employee.getEmployeeId();
        username = employee.getUsername();
        fullName = employee.getFullName();
        role = employee.getRole();
    }

    public String getEmployeeId() { return employeeId; }
    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public String getRole() { return role; }

    /** For menus and navigation only. Store operations check the saved account. */
    public boolean allows(Permission permission) {
        return account.hasPermission(permission);
    }

    @Override
    public String toString() {
        return fullName + " (" + role.charAt(0) + role.substring(1).toLowerCase(java.util.Locale.ROOT) + ")";
    }
}
