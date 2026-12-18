package persistence;

import Setup.CoffeeShop;
import Shifts.AuditLog;
import Shifts.Shift;
import authentication_and_security.Employee;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import util.IdGenerator;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class AppState {
    private final List<Employee> employees = new ArrayList<>();
    private final List<Shift> shifts = new ArrayList<>();
    private final List<AuditLog> auditLogs = new ArrayList<>();
    private final IdGenerator idGenerator;
    private CoffeeShop coffeeShop;

    public AppState() {
        this(new IdGenerator());
    }

    public AppState(IdGenerator idGenerator) {
        this.idGenerator = Objects.requireNonNull(idGenerator, "ID generator is required");
    }

    public synchronized CoffeeShop getCoffeeShop() {
        if (coffeeShop == null) {
            return null;
        }
        return coffeeShop.copy();
    }

    public synchronized List<Employee> getEmployees() { return List.copyOf(employees); }
    public synchronized List<Shift> getShifts() { return List.copyOf(shifts); }
    public synchronized List<AuditLog> getAuditLogs() { return List.copyOf(auditLogs); }

    public synchronized void setCoffeeShop(CoffeeShop coffeeShop) {
        this.coffeeShop = coffeeShop.copy();
    }

    public synchronized void addEmployee(Employee employee) {
        Objects.requireNonNull(employee);
        for (Employee existing : employees) {
            if (existing.getEmployeeId().equals(employee.getEmployeeId())
                    || existing.getUsername().equals(employee.getUsername())) {
                throw new BusinessException(BusinessCode.DUPLICATE_ACCOUNT);
            }
        }
        idGenerator.reserveId(IdGenerator.Category.EMPLOYEE, Integer.parseInt(employee.getEmployeeId()));
        employees.add(employee);
    }

    public synchronized void addShift(Shift shift) {
        Objects.requireNonNull(shift);
        for (Shift existing : shifts) {
            if (existing.getShiftId().equals(shift.getShiftId())) {
                throw new BusinessException(BusinessCode.INTEGRATION_FAILURE);
            }
            if (!existing.isClosed() && !shift.isClosed()
                    && existing.getEmployeeId().equals(shift.getEmployeeId())) {
                throw new BusinessException(BusinessCode.SHIFT_OPEN);
            }
        }
        idGenerator.reserveId(IdGenerator.Category.SHIFT, Integer.parseInt(shift.getShiftId()));
        shifts.add(shift);
    }

    public synchronized void replaceShift(Shift previous, Shift replacement) {
        shifts.set(shifts.indexOf(previous), Objects.requireNonNull(replacement));
    }

    public synchronized void log(Employee actor, AuditLog.Action action, String entityId) {
        String id = Integer.toString(nextId(IdGenerator.Category.AUDIT_LOG));
        auditLogs.add(new AuditLog(id, actor.getEmployeeId(), action, entityId, LocalDateTime.now()));
    }

    public int nextId(IdGenerator.Category category) {
        return idGenerator.nextId(category);
    }
}
