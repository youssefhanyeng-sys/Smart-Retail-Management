package Shifts;

import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;

import java.time.LocalDateTime;

public final class AuditLog {
    public enum Action {
        SETUP, DETAILS, SETTINGS, ADD, EDIT, DISABLE, SALARY, OPEN, CLOSE, PRICE, PASSWORD
    }

    private final String logId;
    private final String employeeId;
    private final Action action;
    private final String entityId;
    private final LocalDateTime timestamp;

    /** Represents a legacy snapshot row that held only its position. */
    public AuditLog() {
        logId = null;
        employeeId = null;
        entityId = null;
        action = null;
        timestamp = null;
    }

    public AuditLog(String logId, String employeeId, Action action, String entityId, LocalDateTime timestamp) {
        if (action == null || timestamp == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.logId = BusinessException.validateId(logId);
        this.employeeId = BusinessException.validateId(employeeId);
        this.action = action;
        this.entityId = BusinessException.validateId(entityId);
        this.timestamp = timestamp;
    }

    public String getLogId() { return logId; }
    public String getEmployeeId() { return employeeId; }
    public Action getAction() { return action; }
    public String getEntityId() { return entityId; }
    public LocalDateTime getTimestamp() { return timestamp; }

    public String getDetails() {
        return timestamp + " | " + logId + " | " + employeeId + " | " + action + " | " + entityId;
    }
}
