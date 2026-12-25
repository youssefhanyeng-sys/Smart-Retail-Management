package authentication_and_security;

import Shifts.AuditLog.Action;
import Shifts.Shift;
import business_errors.BusinessException.BusinessCode;
import business_errors.BusinessException;
import persistence.AppState;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Staff changes for a caller that has already confirmed who the actor is in {@code state}
 * (the live store checks the signed-in account on every command). The rules match
 * {@link EmployeeManager}: managers look after cashiers and baristas, only an owner
 * manages managers and owners, and the last active owner always stays.
 */
public final class StaffAdministration {
    public enum Role {
        OWNER("Owner"), MANAGER("Manager"), CASHIER("Cashier"), BARISTA("Barista");

        private final String label;

        Role(String label) { this.label = label; }

        public String label() { return label; }

        public static Role of(Employee employee) {
            return valueOf(employee.getRole().toUpperCase(Locale.ROOT));
        }
    }

    private StaffAdministration() { }

    public static Employee add(AppState state, Employee actor, Role role, String fullName, String phone,
                               String email, String username, char[] password, LocalDate hired) {
        try {
            require(state, actor);
            if (role == null) throw new BusinessException(BusinessCode.INVALID_INPUT);
            if (!(actor instanceof Owner) && (role == Role.OWNER || role == Role.MANAGER))
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            if (password == null || password.length < 8)
                throw new IllegalArgumentException("Use a password of at least 8 characters.");
            String id = Integer.toString(state.nextId(util.IdGenerator.Category.EMPLOYEE));
            char[] secret = password.clone();
            Employee employee;
            switch (role) {
                case OWNER:
                    employee = new Owner(id, fullName, phone, email, username, BigDecimal.ZERO, hired, secret);
                    break;
                case MANAGER:
                    employee = new Manager(id, fullName, phone, email, username, BigDecimal.ZERO, hired, secret);
                    break;
                case CASHIER:
                    employee = new Cashier(id, fullName, phone, email, username, BigDecimal.ZERO, hired, secret);
                    break;
                case BARISTA:
                    employee = new Barista(id, fullName, phone, email, username, BigDecimal.ZERO, hired, secret);
                    break;
                default:
                    throw new IllegalStateException("Unexpected value: " + (role));
            }
            state.addEmployee(employee);
            state.log(actor, Action.ADD, id);
            return employee;
        } finally {
            Password.clear(password);
        }
    }

    public static void updateContact(AppState state, Employee actor, String id, String fullName, String phone,
                                     String email) {
        require(state, actor);
        Employee target = target(state, actor, id);
        target.updateContact(fullName, phone, email);
        state.log(actor, Action.EDIT, id);
    }

    public static void resetPassword(AppState state, Employee actor, String id, char[] password) {
        try {
            require(state, actor);
            Employee target = target(state, actor, id);
            if (!target.isActive()) throw new IllegalStateException("Reactivate this account first.");
            if (password == null || password.length < 8)
                throw new IllegalArgumentException("Use a password of at least 8 characters.");
            target.changePassword(password.clone());
            state.log(actor, Action.PASSWORD, id);
        } finally {
            Password.clear(password);
        }
    }

    public static void deactivate(AppState state, Employee actor, String id) {
        require(state, actor);
        Employee target = target(state, actor, id);
        if (target == actor) throw new IllegalStateException("You cannot deactivate your own account.");
        if (!target.isActive()) throw new IllegalStateException("This account is already inactive.");
        if (target instanceof Owner) {
            int owners = 0;
            for (Employee employee : state.getEmployees())
                if (employee instanceof Owner && employee.isActive()) owners++;
            if (owners <= 1) throw new BusinessException(BusinessCode.LAST_OWNER);
        }
        for (Shift shift : state.getShifts()) {
            if (id.equals(shift.getEmployeeId()) && !shift.isClosed())
                throw new BusinessException(BusinessCode.SHIFT_OPEN);
        }
        target.deactivate();
        state.log(actor, Action.DISABLE, id);
    }

    private static void require(AppState state, Employee actor) {
        if (state == null || actor == null || !state.getEmployees().contains(actor)
                || !actor.hasPermission(Permission.MANAGE_EMPLOYEES)) {
            throw new BusinessException(BusinessCode.ACCESS_DENIED);
        }
    }

    private static Employee target(AppState state, Employee actor, String id) {
        for (Employee employee : state.getEmployees()) {
            if (!employee.getEmployeeId().equals(id)) continue;
            if (!(actor instanceof Owner) && !(employee instanceof Cashier) && !(employee instanceof Barista)
                    && employee != actor) {
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            }
            return employee;
        }
        throw new BusinessException(BusinessCode.NOT_FOUND);
    }
}
