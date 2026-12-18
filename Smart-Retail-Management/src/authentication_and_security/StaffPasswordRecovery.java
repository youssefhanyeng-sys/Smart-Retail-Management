package authentication_and_security;

import java.io.IOException;
import java.util.Objects;

import Shifts.AuditLog.Action;
import persistence.AppState;
import persistence.StateCoordinator;

public final class StaffPasswordRecovery {
    private final StateCoordinator coordinator;

    public StaffPasswordRecovery(StateCoordinator coordinator) {
        this.coordinator = Objects.requireNonNull(coordinator);
    }

    public String issueCode(String username, char[] currentPassword) throws IOException {
        try {
            return coordinator.update(state -> {
                Employee employee = findActive(state, username);
                if (employee == null || !employee.verifyPassword(currentPassword)) {
                    throw new IllegalArgumentException("Unable to create recovery code.");
                }
                return employee.issueRecoveryCode();
            });
        } finally {
            Password.clear(currentPassword);
        }
    }

    public void reset(String username, String code, char[] replacement) throws IOException {
        try {
            if (replacement == null || replacement.length < 15 || replacement.length > 128) {
                throw new IllegalArgumentException("Use a password of 15 to 128 characters.");
            }
            coordinator.update(state -> {
                Employee employee = findActive(state, username);
                if (employee == null || !employee.resetWithRecoveryCode(code, replacement)) {
                    throw new IllegalArgumentException("Unable to reset password. Check your recovery code.");
                }
                state.log(employee, Action.PASSWORD, employee.getEmployeeId());
                return null;
            });
        } finally {
            Password.clear(replacement);
        }
    }

    private Employee findActive(AppState state, String username) {
        if (username == null || username.isBlank()) return null;
        for (Employee employee : state.getEmployees()) {
            if (employee.isActive() && employee.getUsername().equalsIgnoreCase(username.strip())) {
                return employee;
            }
        }
        return null;
    }
}
