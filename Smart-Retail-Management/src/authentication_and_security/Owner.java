package authentication_and_security;

import java.math.BigDecimal;
import static authentication_and_security.Permission.*;
import java.time.*;
import java.util.Set;

public final class Owner extends Employee {
    Owner(EmployeeRecord stored) {
        super(stored);
    }



    public Owner(String employeeId, String fullName, String phone, String email, String username,
                 BigDecimal salary, LocalDate hireDate, char[] password) {
        super(employeeId, fullName, phone, email, username, salary, hireDate, password);
    }

    @Override
    public String getRole() {
        return "OWNER";
    }

    @Override
    public boolean hasPermission(Permission permission) {
        return isActive() && permission != null;
    }
}
