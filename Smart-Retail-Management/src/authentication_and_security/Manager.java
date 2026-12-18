package authentication_and_security;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;

import static authentication_and_security.Permission.*;

public final class Manager extends Employee {
    Manager(EmployeeRecord stored) {
        super(stored);
    }

    private static final Set<Permission> PERMISSIONS = EnumSet.of(
            MANAGE_EMPLOYEES, MANAGE_PRODUCTS, MANAGE_RECIPES, MANAGE_INVENTORY,
            MANAGE_SUPPLIERS, RECORD_PURCHASE, PROCESS_SALE, APPROVE_DISCOUNT,
            APPROVE_REFUND, PROCESS_REFUND, PREPARE_ORDER, MANAGE_EXPENSES, VIEW_REPORTS);

    public Manager(String employeeId, String fullName, String phone, String email, String username,
                   BigDecimal salary, LocalDate hireDate, char[] password) {
        super(employeeId, fullName, phone, email, username, salary, hireDate, password);
    }

    @Override
    public String getRole() {
        return "MANAGER";
    }

    @Override
    public boolean hasPermission(Permission permission) {
        return isActive() && PERMISSIONS.contains(permission);
    }
}
