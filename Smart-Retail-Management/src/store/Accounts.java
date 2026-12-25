package store;

import Setup.CoffeeShop;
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
import java.util.ArrayList;
import java.util.Collections;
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
    private static final int MAX_SHIFTS_SHOWN = 50;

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
        ReportingEngine engine = new ReportingEngine(new TransactionManager(data), work.expenses, data);
        return engine.generate(from, to);
    }

    /** Net sales (before tax, after discounts and refunds) and sale count for one day. */
    public static class DaySales {
        private final LocalDate day;
        private final BigDecimal netSales;
        private final int sales;

        public DaySales(LocalDate day, BigDecimal netSales, int sales) {
            this.day = day;
            this.netSales = netSales;
            this.sales = sales;
        }

        public LocalDate getDay() {
            return day;
        }

        public BigDecimal getNetSales() {
            return netSales;
        }

        public int getSales() {
            return sales;
        }
    }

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
        ReportingEngine engine = new ReportingEngine(new TransactionManager(data), work.expenses, data);
        List<DaySales> days = new java.util.ArrayList<>();
        for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
            FinancialReport one = engine.generate(day, day);
            days.add(new DaySales(day, one.netSales(), one.getSalesCount()));
        }
        return days;
    }

    public String currency() {
        CoffeeShop shop = state.getCurrentState().getCoffeeShop();
        return shop == null || shop.getSettings() == null ? "" : shop.getSettings().getCurrency();
    }

    // ================= EXPENSES =================

    public static class ExpenseView {
        private final int id;
        private final LocalDate date;
        private final Expense.Category category;
        private final String description;
        private final BigDecimal amount;
        private final String paymentReference;

        public ExpenseView(int id, LocalDate date, Expense.Category category, String description,
                BigDecimal amount, String paymentReference) {
            this.id = id;
            this.date = date;
            this.category = category;
            this.description = description;
            this.amount = amount;
            this.paymentReference = paymentReference;
        }

        public int getId() {
            return id;
        }

        public LocalDate getDate() {
            return date;
        }

        public Expense.Category getCategory() {
            return category;
        }

        public String getDescription() {
            return description;
        }

        public BigDecimal getAmount() {
            return amount;
        }

        public String getPaymentReference() {
            return paymentReference;
        }
    }

    public ExpenseView recordExpense(StaffSession session, Expense.Category category, String description,
                                     BigDecimal amount, LocalDate date, String paymentReference) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            Employee actor = LiveStore.resolve(data, session, MANAGE_EXPENSES);
            Workspace work = new Workspace(data, actor, clock);
            Expense expense = work.expenses.recordExpense(actor, category, description, amount,
                    date == null ? LocalDate.now(clock) : date, paymentReference);
            work.writeBack();
            ExpenseView result = view(expense);
            state.saveChange(data);
            return result;
        }
    }

    /** Expenses dated in the range, newest first. */
    public List<ExpenseView> expenses(StaffSession session, LocalDate from, LocalDate to) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, MANAGE_EXPENSES, VIEW_REPORTS);
        List<Expense> sorted = new ArrayList<>(new Workspace(data, actor, clock).expenses.listExpenses(from, to));
        sorted.sort(new Comparator<Expense>() {
            @Override
            public int compare(Expense first, Expense second) {
                int result = second.getDate().compareTo(first.getDate());
                if (result != 0) {
                    return result;
                }
                return Integer.compare(second.getTransactionId(), first.getTransactionId());
            }
        });
        List<ExpenseView> result = new ArrayList<>();
        for (Expense expense : sorted) {
            result.add(Accounts.view(expense));
        }
        return Collections.unmodifiableList(result);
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
    public static class ShiftView {
        private final String id;
        private final String employeeName;
        private final LocalDateTime opened;
        private final LocalDateTime closed;
        private final BigDecimal openingCash;
        private final BigDecimal expectedCash;
        private final BigDecimal countedCash;
        private final BigDecimal difference;

        public ShiftView(String id, String employeeName, LocalDateTime opened, LocalDateTime closed,
                BigDecimal openingCash, BigDecimal expectedCash, BigDecimal countedCash,
                BigDecimal difference) {
            this.id = id;
            this.employeeName = employeeName;
            this.opened = opened;
            this.closed = closed;
            this.openingCash = openingCash;
            this.expectedCash = expectedCash;
            this.countedCash = countedCash;
            this.difference = difference;
        }

        public String getId() {
            return id;
        }

        public String getEmployeeName() {
            return employeeName;
        }

        public LocalDateTime getOpened() {
            return opened;
        }

        public LocalDateTime getClosed() {
            return closed;
        }

        public BigDecimal getOpeningCash() {
            return openingCash;
        }

        public BigDecimal getExpectedCash() {
            return expectedCash;
        }

        public BigDecimal getCountedCash() {
            return countedCash;
        }

        public BigDecimal getDifference() {
            return difference;
        }

        public boolean open() { return closed == null; }
    }

    /** The signed-in person's open shift, or null. */
    public ShiftView currentShift(StaffSession session) {
        AppState data = state.getCurrentState();
        Employee actor = LiveStore.resolve(data, session, PROCESS_SALE);
        for (Shift shift : data.getShifts()) {
            if (!shift.isClosed() && shift.getEmployeeId().equals(actor.getEmployeeId())) {
                return view(data, shift);
            }
        }
        return null;
    }

    /** Opens a shift with the cash float in the drawer. The cashier confirms with their password. */
    public ShiftView openShift(StaffSession session, char[] password, BigDecimal openingCash) throws IOException {
        return changeShift(session, password, openingCash, true);
    }

    /** Closes the shift with the cash counted in the drawer, and shows any difference. */
    public ShiftView closeShift(StaffSession session, char[] password, BigDecimal countedCash) throws IOException {
        return changeShift(session, password, countedCash, false);
    }

    /** Recent shifts for every employee, newest first. Owners and managers only. */
    public List<ShiftView> shifts(StaffSession session) {
        AppState data = state.getCurrentState();
        LiveStore.resolve(data, session, MANAGE_EMPLOYEES);
        List<Shift> recent = new ArrayList<>();
        for (Shift shift : data.getShifts()) {
            if (shift.getShiftId() != null) {
                recent.add(shift);
            }
        }
        recent.sort(new Comparator<Shift>() {
            @Override
            public int compare(Shift first, Shift second) {
                return second.getStartTime().compareTo(first.getStartTime());
            }
        });
        List<ShiftView> result = new ArrayList<>();
        for (int i = 0; i < recent.size() && i < MAX_SHIFTS_SHOWN; i++) {
            result.add(view(data, recent.get(i)));
        }
        return Collections.unmodifiableList(result);
    }

    /** Opens a shift when {@code open} is true and closes it otherwise; {@code cash} is the money counted. */
    private ShiftView changeShift(StaffSession session, char[] password, BigDecimal cash, boolean open)
            throws IOException {
        char[] secret = password.clone();
        try {
            synchronized (state) {
                AppState data = state.startChange();
                LiveStore.resolve(data, session, PROCESS_SALE);
                // Mina's ShiftService works for the person signed in on this data, so the
                // cashier signs in again: cash handovers need the person, not just the till.
                AuthenticationService auth = new AuthenticationService(new EmployeeManager(data));
                Employee employee = auth.login(session.getUsername(), secret);
                if (!employee.getEmployeeId().equals(session.getEmployeeId()))
                    throw new SecurityException("Sign in as yourself to open or close your shift.");
                ShiftService service = new ShiftService(data, auth);
                Shift shift;
                if (open) {
                    shift = service.openShift(employee, cash);
                } else {
                    shift = service.closeShift(employee, cash);
                }
                ShiftView result = view(data, shift);
                state.saveChange(data);
                return result;
            }
        } finally {
            Password.clear(secret);
            Password.clear(password);
        }
    }

    private static ShiftView view(AppState data, Shift shift) {
        String name = "Employee " + shift.getEmployeeId();
        for (Employee employee : data.getEmployees()) {
            if (employee.getEmployeeId().equals(shift.getEmployeeId())) {
                name = employee.getFullName();
                break;
            }
        }
        BigDecimal expected = shift.calculateExpectedCash(data.getTransactions());
        BigDecimal difference = shift.getEndTime() == null ? null : shift.getClosingCash().subtract(expected);
        return new ShiftView(shift.getShiftId(), name, shift.getStartTime(), shift.getEndTime(),
                shift.getOpeningCash(), expected, shift.getEndTime() == null ? null : shift.getClosingCash(),
                difference);
    }
}
