package authentication_and_security;

import java.math.BigDecimal;
import static authentication_and_security.Permission.*;
import java.time.*;


public final class Cashier extends Employee {
    Cashier(EmployeeRecord stored) {
        super(stored);
    }

    public Cashier(String employeeId, String fullName, String phone, String email, String username,
                   BigDecimal salary, LocalDate hireDate, char[] password) {
        super(employeeId, fullName, phone, email, username, salary, hireDate, password);
    }
    @Override
    public String getRole() {
        return "CASHIER";
    }
    @Override
    public boolean hasPermission(Permission p) {

        return isActive() && (p == PROCESS_SALE || p == PROCESS_REFUND);
    }
}
