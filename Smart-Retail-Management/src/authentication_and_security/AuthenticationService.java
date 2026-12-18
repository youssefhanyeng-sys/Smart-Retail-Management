package authentication_and_security;

import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import persistence.AppState;
import Shifts.AuditLog.Action;

public final class AuthenticationService {
    private final EmployeeManager employees;
    private final AppState state;
    private Employee currentEmployee;

    public AuthenticationService(EmployeeManager employees) {
        if (employees == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.employees = employees;
        this.state = employees.getState();
        employees.setAuthenticationService(this);
    }

    public Employee login(String username, char[] password) {
        synchronized (state) {
            currentEmployee = null;
            try {
                Employee employee = employees.findByUsername(username);
                if (employee == null || !employee.verifyPassword(password)) {
                    throw new BusinessException(BusinessCode.INVALID_LOGIN);
                }
                currentEmployee = employee;
                return employee;
            } catch (BusinessException error) {
                if (error.getBusinessCode() == BusinessCode.INVALID_INPUT) {
                    throw new BusinessException(BusinessCode.INVALID_LOGIN);
                }
                throw error;
            } finally {
                Password.clear(password);
            }
        }
    }

    public void logout() {
        synchronized (state) {
            currentEmployee = null;
        }
    }

    public Employee getCurrentEmployee() {
        synchronized (state) {
            if (currentEmployee == null || !currentEmployee.isActive()) {
                currentEmployee = null;
                throw new BusinessException(BusinessCode.SESSION_REQUIRED);
            }
            return currentEmployee;
        }
    }

    public Employee authorize(AppState data, Employee claimed, Permission permission) {
        synchronized (state) {
            if (data != state) {
                throw new BusinessException(BusinessCode.INTEGRATION_FAILURE);
            }
            Employee employee = getCurrentEmployee();
            if (claimed != employee || !employee.hasPermission(permission)) {
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            }
            return employee;
        }
    }

    public boolean checkPermission(Permission permission) {
        synchronized (state) {
            return currentEmployee != null && currentEmployee.hasPermission(permission);
        }
    }

    public void requirePermission(Permission permission) {
        synchronized (state) {
            if (!getCurrentEmployee().hasPermission(permission)) {
                throw new BusinessException(BusinessCode.ACCESS_DENIED);
            }
        }
    }

    public void changePassword(char[] currentPassword, char[] newPassword) {
        synchronized (state) {
            try {
                Employee employee = getCurrentEmployee();
                if (!employee.verifyPassword(currentPassword)) {
                    throw new BusinessException(BusinessCode.INVALID_LOGIN);
                }
                employee.changePassword(newPassword);
                state.log(employee, Action.PASSWORD, employee.getEmployeeId());
            } finally {
                Password.clear(currentPassword);
                Password.clear(newPassword);
            }
        }
    }
}
