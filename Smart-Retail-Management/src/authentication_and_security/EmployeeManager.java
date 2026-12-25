package authentication_and_security;

import Shifts.AuditLog.Action;
import Shifts.Shift;
import business_errors.BusinessException.BusinessCode;
import business_errors.BusinessException;
import persistence.AppState;
import util.IdGenerator.Category;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public final class EmployeeManager {
    private final AppState state;
    private AuthenticationService auth;

    public EmployeeManager(AppState state) {
        if (state == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.state = state;
    }

    AppState getState() {
        return state;
    }

    void setAuthenticationService(AuthenticationService session) {
        synchronized (state) {
            if (auth != null || session == null) {
                throw new BusinessException(BusinessCode.INTEGRATION_FAILURE);
            }
            auth = session;
        }
    }

    private AuthenticationService authentication() {
        if (auth == null) {
            throw new BusinessException(BusinessCode.SESSION_REQUIRED);
        }
        return auth;
    }

    private void checkTarget(Employee actor, Employee target) {
        if (!(actor instanceof Owner) && !(target instanceof Cashier) && !(target instanceof Barista)) {
            throw new BusinessException(BusinessCode.ACCESS_DENIED);
        }
    }

    private int ownerCount() {
        int count = 0;
        for (Employee employee : state.getEmployees()) {
            if (employee instanceof Owner && employee.isActive()) {
                count++;
            }
        }
        return count;
    }

    private Employee lookup(String id) {
        BusinessException.validateId(id);
        for (Employee employee : state.getEmployees()) {
            if (employee.getEmployeeId().equals(id)) {
                return employee;
            }
        }
        throw new BusinessException(BusinessCode.NOT_FOUND);
    }

    private void checkUniqueUsername(Employee candidate, Employee original) {
        for (Employee employee : state.getEmployees()) {
            if (employee == original) {
                continue;
            }
            if (employee.getUsername().equals(candidate.getUsername())) {
                throw new BusinessException(BusinessCode.DUPLICATE_ACCOUNT);
            }
        }
    }

    public enum Role {
        OWNER, MANAGER, CASHIER, BARISTA
    }

    public Employee createEmployee(
            Employee actor, Role role, String fullName, String phone, String email,
            String username, BigDecimal salary, LocalDate hireDate, char[] password) {
        try {
            synchronized (state) {
                Employee account = authentication().authorize(state, actor, Permission.MANAGE_EMPLOYEES);
                if (role == null) {
                    throw new BusinessException(BusinessCode.INVALID_INPUT);
                }
                if (!(account instanceof Owner) && (role == Role.OWNER || role == Role.MANAGER)) {
                    throw new BusinessException(BusinessCode.ACCESS_DENIED);
                }
                BigDecimal checkedSalary = BusinessException.validateAmount(salary);
                if (!account.hasPermission(Permission.MANAGE_SALARIES) && checkedSalary.signum() != 0) {
                    throw new BusinessException(BusinessCode.ACCESS_DENIED);
                }
                String id = Integer.toString(state.nextId(Category.EMPLOYEE));
                Employee employee;
                switch (role) {
                    case OWNER:
                        employee = new Owner(id, fullName, phone, email, username, checkedSalary, hireDate, password);
                        break;
                    case MANAGER:
                        employee = new Manager(id, fullName, phone, email, username, checkedSalary, hireDate, password);
                        break;
                    case CASHIER:
                        employee = new Cashier(id, fullName, phone, email, username, checkedSalary, hireDate, password);
                        break;
                    case BARISTA:
                        employee = new Barista(id, fullName, phone, email, username, checkedSalary, hireDate, password);
                        break;
                    default:
                        throw new IllegalStateException("Unexpected value: " + (role));
                }
                addEmployee(actor, employee);
                return employee;
            }
        } finally {
            Password.clear(password);
        }
    }

    public void addEmployee(Employee actor, Employee employee) {
        synchronized (state) {
            Employee account = authentication().authorize(state, actor, Permission.MANAGE_EMPLOYEES);
            if (!(employee instanceof Owner || employee instanceof Manager
                    || employee instanceof Cashier || employee instanceof Barista) || !employee.isActive()) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            checkTarget(account, employee);
            if (!account.hasPermission(Permission.MANAGE_SALARIES) && employee.getSalary().signum() != 0) {
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            }
            state.addEmployee(employee);
            state.log(account, Action.ADD, employee.getEmployeeId());
        }
    }

    public void updateEmployee(Employee actor, Employee replacement) {
        synchronized (state) {
            Employee account = authentication().authorize(state, actor, Permission.MANAGE_EMPLOYEES);
            if (replacement == null) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            Employee original = lookup(replacement.getEmployeeId());
            checkTarget(account, original);
            if (original.getClass() != replacement.getClass()) {
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            }
            checkUniqueUsername(replacement, original);
            original.edit(replacement);
            state.log(account, Action.EDIT, original.getEmployeeId());
        }
    }

    public void deactivateEmployee(Employee actor, String id) {
        synchronized (state) {
            Employee account = authentication().authorize(state, actor, Permission.MANAGE_EMPLOYEES);
            Employee target = lookup(id);
            checkTarget(account, target);
            if (!target.isActive()) {
                throw new BusinessException(BusinessCode.INVALID_INPUT);
            }
            if (target instanceof Owner && ownerCount() == 1) {
                throw new BusinessException(BusinessCode.LAST_OWNER);
            }
            for (Shift shift : state.getShifts()) {
                if (id.equals(shift.getEmployeeId()) && !shift.isClosed()) {
                    throw new BusinessException(BusinessCode.SHIFT_OPEN);
                }
            }
            target.deactivate();
            state.log(account, Action.DISABLE, id);
        }
    }

    public void changeSalary(Employee actor, String id, BigDecimal salary) {
        synchronized (state) {
            Employee account = authentication().authorize(state, actor, Permission.MANAGE_SALARIES);
            lookup(id).setSalary(salary);
            state.log(account, Action.SALARY, id);
        }
    }

    public Employee findEmployee(String id) {
        synchronized (state) {
            Employee account = authentication().getCurrentEmployee();
            if (!account.getEmployeeId().equals(id) && !account.hasPermission(Permission.MANAGE_EMPLOYEES)) {
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            }
            return lookup(id);
        }
    }

    Employee findByUsername(String name) {
        String username = Employee.normalizeUsername(name);
        for (Employee employee : state.getEmployees()) {
            if (employee.getUsername().equals(username)) {
                return employee;
            }
        }
        return null;
    }

    public List<Employee> getActiveEmployees() {
        synchronized (state) {
            authentication().requirePermission(Permission.MANAGE_EMPLOYEES);
            List<Employee> active = new ArrayList<>();
            for (Employee employee : state.getEmployees()) {
                if (employee.isActive()) {
                    active.add(employee);
                }
            }
            return List.copyOf(active);
        }
    }
}
