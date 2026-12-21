package store;

import Shifts.Shift;
import Shifts.ShiftService;
import authentication_and_security.AuthenticationService;
import authentication_and_security.Employee;
import authentication_and_security.EmployeeManager;
import authentication_and_security.Password;
import expense_transaction_queries.Expense;
import expense_transaction_queries.FinancialReport;
import expense_transaction_queries.ReportingEngine;
import expense_transaction_queries.TransactionManager;
import persistence.AppState;
import persistence.StateCoordinator;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import static authentication_and_security.Permission.*;

/**
 * Money that is not a sale: the profit and loss report, operating expenses and cash
 * shifts. Reports read the saved data only; expenses and shifts are saved like every
 * other change, in one update or not at all.
 */
public final class Accounts {
    private final StateCoordinator state;
    private final Clock clock;

    Accounts(StateCoordinator state, Clock clock) {
        this.state = Objects.requireNonNull(state);
        this.clock = Objects.requireNonNull(clock);
    }

    // ================= REPORTS =================

    /** Profit and loss for the dates, both included. Owners and managers only. */
    public FinancialReport report(StaffSession session, LocalDate from, LocalDate to) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, VIEW_REPORTS);
        Workspace work = new Workspace(data, actor, clock);
        return new ReportingEngine(new TransactionManager(data::getTransactions), work.expenses,
                data::getStockMovements).generate(from, to);
    }

    /** Net sales (before tax, after discounts and refunds) and sale count for one day. */
    public record DaySales(LocalDate day, BigDecimal netSales, int sales) { }

    /**
     * One entry per day from {@code from} to {@code to}, both included, for the sales chart.
     * Each day is worked out by the same engine as the report, so the bars add up to it.
     */
    public List<DaySales> salesByDay(StaffSession session, LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from))
            throw new IllegalArgumentException("Choose a start date on or before the end date.");
        if (java.time.temporal.ChronoUnit.DAYS.between(from, to) > 366)
            throw new IllegalArgumentException("Choose at most one year.");
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, VIEW_REPORTS);
        Workspace work = new Workspace(data, actor, clock);
        ReportingEngine engine = new ReportingEngine(new TransactionManager(data::getTransactions), work.expenses,
                data::getStockMovements);
        List<DaySales> days = new java.util.ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            FinancialReport one = engine.generate(day, day);
            days.add(new DaySales(day, one.netSales(), one.salesCount()));
        }
        return days;
    }

    public String currency() {
        var shop = state.getCurrentState().getCoffeeShop();
        return shop == null || shop.getSettings() == null ? "" : shop.getSettings().getCurrency();
    }

    // ================= EXPENSES =================

    public record ExpenseView(int id, LocalDate date, Expense.Category category, String description,
                              BigDecimal amount, String paymentReference) { }

    public ExpenseView recordExpense(StaffSession session, Expense.Category category, String description,
                                     BigDecimal amount, LocalDate date, String paymentReference) throws IOException {
        return state.update(data -> {
            Employee actor = LiveStore.resolve(data, session, MANAGE_EXPENSES);
            Workspace work = new Workspace(data, actor, clock);
            Expense expense = work.expenses.recordExpense(actor, category, description, amount,
                    date == null ? LocalDate.now(clock) : date, paymentReference);
            work.writeBack();
            return view(expense);
        });
    }

    /** Expenses dated in the range, newest first. */
    public List<ExpenseView> expenses(StaffSession session, LocalDate from, LocalDate to) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, MANAGE_EXPENSES, VIEW_REPORTS);
        return new Workspace(data, actor, clock).expenses.listExpenses(from, to).stream()
                .sorted(Comparator.comparing(Expense::getDate).thenComparingInt(Expense::getTransactionId).reversed())
                .map(Accounts::view).toList();
    }

    private static ExpenseView view(Expense expense) {
        return new ExpenseView(expense.getTransactionId(), expense.getDate(), expense.getCategory(),
                expense.getDescription(), expense.getAmount(), expense.getPaymentReference());
    }

    // ================= SHIFTS =================

    /**
     * A cash shift. {@code expectedCash} is the opening float plus cash sales minus cash
     * refunds taken on this shift; {@code difference} is counted minus expected once closed.
     */
    public record ShiftView(String id, String employeeName, LocalDateTime opened, LocalDateTime closed,
                            BigDecimal openingCash, BigDecimal expectedCash, BigDecimal countedCash,
                            BigDecimal difference) {
        public boolean open() { return closed == null; }
    }

    /** The signed-in person's open shift, or null. */
    public ShiftView currentShift(StaffSession session) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, PROCESS_SALE);
        return data.getShifts().stream().filter(s -> !s.isClosed() && s.getEmployeeId().equals(actor.getEmployeeId()))
                .findFirst().map(s -> view(data, s)).orElse(null);
    }

    /** Opens a shift with the cash float in the drawer. The cashier confirms with their password. */
    public ShiftView openShift(StaffSession session, char[] password, BigDecimal openingCash) throws IOException {
        return shiftChange(session, password, (service, employee) -> service.openShift(employee, openingCash));
    }

    /** Closes the shift with the cash counted in the drawer, and shows any difference. */
    public ShiftView closeShift(StaffSession session, char[] password, BigDecimal countedCash) throws IOException {
        return shiftChange(session, password, (service, employee) -> service.closeShift(employee, countedCash));
    }

    /** Recent shifts for every employee, newest first. Owners and managers only. */
    public List<ShiftView> shifts(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_EMPLOYEES);
        return data.getShifts().stream().filter(s -> s.getShiftId() != null)
                .sorted(Comparator.comparing(Shift::getStartTime).reversed())
                .limit(50).map(s -> view(data, s)).toList();
    }

    private interface ShiftStep {
        Shift apply(ShiftService service, Employee employee);
    }

    private ShiftView shiftChange(StaffSession session, char[] password, ShiftStep step) throws IOException {
        char[] secret = password.clone();
        try {
            return state.update(data -> {
                LiveStore.resolve(data, session, PROCESS_SALE);
                // Mina's ShiftService works for the person signed in on this data, so the
                // cashier signs in again: cash handovers need the person, not just the till.
                AuthenticationService auth = new AuthenticationService(new EmployeeManager(data));
                Employee employee = auth.login(session.getUsername(), secret);
                if (!employee.getEmployeeId().equals(session.getEmployeeId()))
                    throw new SecurityException("Sign in as yourself to open or close your shift.");
                return view(data, step.apply(new ShiftService(data, auth), employee));
            });
        } finally {
            Password.clear(secret);
            Password.clear(password);
        }
    }

    private static ShiftView view(AppState data, Shift shift) {
        String name = data.getEmployees().stream().filter(e -> e.getEmployeeId().equals(shift.getEmployeeId()))
                .map(Employee::getFullName).findFirst().orElse("Employee " + shift.getEmployeeId());
        BigDecimal expected = shift.calculateExpectedCash(data.getTransactions());
        BigDecimal difference = shift.getEndTime() == null ? null : shift.getClosingCash().subtract(expected);
        return new ShiftView(shift.getShiftId(), name, shift.getStartTime(), shift.getEndTime(),
                shift.getOpeningCash(), expected, shift.getEndTime() == null ? null : shift.getClosingCash(),
                difference);
    }
}
