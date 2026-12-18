package Shifts;

import Shifts.AuditLog.Action;
import authentication_and_security.AuthenticationService;
import authentication_and_security.Employee;
import authentication_and_security.Permission;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import persistence.AppState;
import util.IdGenerator.Category;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public final class ShiftService {
    private final AppState state;
    private final AuthenticationService auth;

    public ShiftService(AppState state, AuthenticationService auth) {
        if (state == null || auth == null) {
            throw new BusinessException(BusinessCode.INVALID_INPUT);
        }
        this.state = state;
        this.auth = auth;
    }

    private Shift findOpen(String employeeId) {
        for (Shift shift : state.getShifts()) {
            if (employeeId.equals(shift.getEmployeeId()) && !shift.isClosed()) {
                return shift;
            }
        }
        return null;
    }

    public Shift openShift(Employee employee, BigDecimal cash) {
        synchronized (state) {
            Employee actor = auth.authorize(state, employee, Permission.PROCESS_SALE);
            if (findOpen(actor.getEmployeeId()) != null) {
                throw new BusinessException(BusinessCode.SHIFT_OPEN);
            }
            BusinessException.validateAmount(cash);
            String id = Integer.toString(state.nextId(Category.SHIFT));
            Shift shift = new Shift(id, actor.getEmployeeId(), cash, LocalDateTime.now());
            state.addShift(shift);
            state.log(actor, Action.OPEN, id);
            return shift;
        }
    }

    public Shift closeShift(Employee employee, BigDecimal cash) {
        synchronized (state) {
            Employee actor = auth.authorize(state, employee, Permission.PROCESS_SALE);
            Shift current = findOpen(actor.getEmployeeId());
            if (current == null) {
                throw new BusinessException(BusinessCode.NO_SHIFT);
            }
            Shift closed = current.closeShift(cash, LocalDateTime.now());
            state.replaceShift(current, closed);
            state.log(actor, Action.CLOSE, closed.getShiftId());
            return closed;
        }
    }

    private void checkHistoryAccess(String employeeId) {
        Employee actor = auth.getCurrentEmployee();
        if (actor.getEmployeeId().equals(employeeId)) {
            auth.authorize(state, actor, Permission.PROCESS_SALE);
        } else {
            auth.authorize(state, actor, Permission.MANAGE_EMPLOYEES);
        }
    }

    public Shift getActiveShift(String employeeId) {
        synchronized (state) {
            checkHistoryAccess(BusinessException.validateId(employeeId));
            return findOpen(employeeId);
        }
    }

    public List<Shift> getShiftHistory(String employeeId) {
        synchronized (state) {
            checkHistoryAccess(BusinessException.validateId(employeeId));
            List<Shift> history = new ArrayList<>();
            for (Shift shift : state.getShifts()) {
                if (employeeId.equals(shift.getEmployeeId())) {
                    history.add(shift);
                }
            }
            return List.copyOf(history);
        }
    }
}
