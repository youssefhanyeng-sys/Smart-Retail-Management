package authentication_and_security;

import java.math.BigDecimal;
import static authentication_and_security.Permission.*;
import java.time.*;


public final class Barista extends Employee {
    Barista(EmployeeRecord stored) {
        super(stored);
    }

    public Barista(String employeeId, String fullName, String phone, String email, String username,
                   BigDecimal salary, LocalDate hireDate, char[] password) {
        super(employeeId, fullName, phone, email, username, salary, hireDate, password);
    }
    @Override
    public String getRole() {
        return "BARISTA";
    }
    @Override
    public boolean hasPermission(Permission p) {
        return isActive() && p == PREPARE_ORDER;
    }
}
