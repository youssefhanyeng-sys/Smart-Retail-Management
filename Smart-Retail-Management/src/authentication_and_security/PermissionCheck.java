package authentication_and_security;

/** Anything that can say whether an employee may do something. */
public interface PermissionCheck {
    boolean isAllowed(Employee employee, Permission permission);
}
