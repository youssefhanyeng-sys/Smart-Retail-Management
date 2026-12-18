package business_tests;

import Setup.BusinessService;
import Setup.CoffeeShop;
import Setup.StoreSettings;
import Shifts.AuditLog;
import Shifts.Shift;
import Shifts.ShiftService;
import authentication_and_security.*;
import business_errors.BusinessException;
import business_errors.BusinessException.BusinessCode;
import payment.CardPayment;
import payment.CashPayment;
import persistence.AppState;
import transaction.Transaction;
import transaction.returns.Return;
import transaction.returns.ReturnItem;
import transaction.sale.Sale;
import transaction.sale.SaleItem;
import util.IdGenerator.Category;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class BusinessServicesTest {
    private static final LocalDate HIRE_DATE = LocalDate.of(2026, 1, 1);
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static int passed;

    public static void main(String[] args) {
        AppState state = new AppState();
        EmployeeManager employees = new EmployeeManager(state);
        AuthenticationService auth = new AuthenticationService(employees);
        BusinessService business = new BusinessService(state, auth);
        ShiftService shifts = new ShiftService(state, auth);

        passwordChecks();
        Owner owner = new Owner("1", "Owner", "010", "owner@example.test", "owner", ZERO, HIRE_DATE, testPassword());
        CoffeeShop shop = new CoffeeShop("1", "Coffee Shop", "Cairo", "010", "shop@example.test", "",
                new StoreSettings("egp", LocalTime.of(20, 0), LocalTime.of(2, 0)));
        business.configureBusiness(shop, owner);
        check(state.nextId(Category.EMPLOYEE) == 2, "shared ID generator reserves the first owner's ID");
        failWith(BusinessCode.SETUP_COMPLETE, () -> business.configureBusiness(shop, owner));
        check(shop.isOpen(LocalDateTime.of(2026, 1, 1, 0, 30)), "overnight hours");
        check(!shop.isOpen(LocalDateTime.of(2026, 1, 1, 2, 0)), "closing boundary");
        try {
            new StoreSettings("EGP", null, LocalTime.NOON);
            throw new AssertionError("Expected invalid store hours");
        } catch (IllegalArgumentException expected) {
            check(true, "missing store hours are rejected");
        }
        shop.updateBusinessDetails("Edited outside service", "Cairo", "010", "shop@example.test", "");
        check(state.getCoffeeShop().getName().equals("Coffee Shop"), "setup copies the shop");

        failWith(BusinessCode.SESSION_REQUIRED, () -> employees.getActiveEmployees());
        failWith(BusinessCode.INVALID_LOGIN, () -> auth.login("unknown", testPassword()));
        char[] login = testPassword();
        check(auth.login(" OWNER ", login) == owner && cleared(login), "login normalizes username and clears input");
        check(auth.checkPermission(Permission.VIEW_REPORTS), "owner can view reports");
        failWith(BusinessCode.LAST_OWNER, () -> employees.deactivateEmployee(owner, "1"));
        business.updateBusiness(owner, shop);
        check(state.getCoffeeShop().getName().equals("Edited outside service"), "owner updates business details");
        business.updateSettings(owner, new StoreSettings("EGP", LocalTime.of(8, 0), LocalTime.of(23, 0)));
        check(state.getCoffeeShop().getSettings().getOpeningTime().equals(LocalTime.of(8, 0)), "owner updates store hours");

        Manager manager = new Manager("2", "Manager", "010", "manager@example.test",
                "manager", ZERO, HIRE_DATE, testPassword());
        Cashier cashier = cashier("3", "cashier", ZERO);
        Barista barista = new Barista("4", "Barista", "010", "barista@example.test",
                "barista", ZERO, HIRE_DATE, testPassword());
        employees.addEmployee(owner, manager);
        employees.addEmployee(owner, cashier);
        employees.addEmployee(owner, barista);
        check(state.nextId(Category.EMPLOYEE) == 5, "shared ID generator reserves registered employee IDs");
        failWith(BusinessCode.DUPLICATE_ACCOUNT, () -> employees.addEmployee(owner, cashier("3", "other", ZERO)));
        failWith(BusinessCode.DUPLICATE_ACCOUNT, () -> employees.addEmployee(owner, cashier("5", "CASHIER", ZERO)));
        employees.changeSalary(owner, "3", BigDecimal.TEN);
        employees.updateEmployee(owner, cashier("3", "renamed", ZERO));
        check(cashier.getSalary().equals(BigDecimal.TEN) && cashier.getUsername().equals("renamed"),
                "profile editing preserves salary and changes username");
        failWith(BusinessCode.INVALID_LOGIN, () -> auth.login("cashier", testPassword()));

        auth.login("manager", testPassword());
        check(auth.checkPermission(Permission.VIEW_REPORTS), "manager can view reports");
        failWith(BusinessCode.ACCESS_DENIED, () -> employees.changeSalary(manager, "3", ZERO));
        failWith(BusinessCode.ACCESS_DENIED, () -> employees.addEmployee(manager, cashier("5", "paid", BigDecimal.ONE)));
        failWith(BusinessCode.ACCESS_DENIED, () -> employees.deactivateEmployee(manager, "1"));
        failWith(BusinessCode.ACCESS_DENIED, () -> business.updateBusiness(owner, shop));

        auth.login("barista", testPassword());
        check(auth.checkPermission(Permission.PREPARE_ORDER), "barista prepares orders");
        failWith(BusinessCode.ACCESS_DENIED, () -> shifts.openShift(barista, ZERO));

        auth.login("renamed", testPassword());
        check(!auth.checkPermission(Permission.VIEW_REPORTS), "cashier cannot view reports");
        failWith(BusinessCode.NO_SHIFT, () -> shifts.closeShift(cashier, ZERO));
        Cashier impersonator = cashier("3", "renamed", ZERO);
        failWith(BusinessCode.ACCESS_DENIED, () -> shifts.openShift(impersonator, ZERO));
        Shift opened = shifts.openShift(cashier, new BigDecimal("100"));
        failWith(BusinessCode.SHIFT_OPEN, () -> shifts.openShift(cashier, ZERO));
        check(shifts.getActiveShift("3") == opened, "finds employee's open shift");
        auth.login("owner", testPassword());
        failWith(BusinessCode.SHIFT_OPEN, () -> employees.deactivateEmployee(owner, "3"));
        auth.login("renamed", testPassword());
        Shift closed = shifts.closeShift(cashier, new BigDecimal("111"));
        check(closed.isClosed() && shifts.getActiveShift("3") == null, "close removes the active shift");
        check(shifts.getShiftHistory("3").equals(List.of(closed)), "closed shift stays in history");
        cashChecks(opened, closed);

        char[] replacement = "new-test-value".toCharArray();
        auth.changePassword(testPassword(), replacement);
        check(cleared(replacement), "password change clears temporary input");
        failWith(BusinessCode.INVALID_LOGIN, () -> auth.login("renamed", testPassword()));
        auth.login("renamed", "new-test-value".toCharArray());
        auth.login("owner", testPassword());
        employees.deactivateEmployee(owner, "3");
        check(employees.findEmployee("3") == cashier && !cashier.isActive(), "deactivated employee remains in history");
        check(!employees.getActiveEmployees().contains(cashier), "deactivated employee absent from active list");
        failWith(BusinessCode.DUPLICATE_ACCOUNT, () -> employees.addEmployee(owner, cashier("3", "other", ZERO)));
        char[] rejected = "new-test-value".toCharArray();
        failWith(BusinessCode.INVALID_LOGIN, () -> auth.login("renamed", rejected));
        check(cleared(rejected) && !auth.checkPermission(Permission.PROCESS_SALE), "inactive login clears input and denies access");

        auditChecks(state.getAuditLogs());
        System.out.println("ALL " + passed + " BUSINESS CHECKS PASSED");
    }

    private static void passwordChecks() {
        char[] entered = testPassword();
        Password password = new Password(entered);
        check(cleared(entered), "hashing clears the input");
        char[] wrong = {'x'};
        check(!password.verifyPassword(wrong) && cleared(wrong), "wrong password is rejected and cleared");
        char[] rejected = testPassword();
        failWith(BusinessCode.INVALID_INPUT, () -> new Cashier("bad-id", "Cashier", "010",
                "cashier@example.test", "cashier", ZERO, HIRE_DATE, rejected));
        check(cleared(rejected), "invalid employee constructor clears input");
        check(password.verifyPassword(testPassword()), "right password verifies");
    }

    private static void cashChecks(Shift open, Shift closed) {
        LocalDateTime now = closed.getStartTime();
        int shiftId = Integer.parseInt(closed.getShiftId());
        BigDecimal price = new BigDecimal("15");
        BigDecimal refund = new BigDecimal("5");
        SaleItem item = new SaleItem(1, 1, "Coffee", "", "", BigDecimal.ONE, price, ZERO, ZERO, ZERO);
        CashPayment cash = new CashPayment(new BigDecimal("20"));
        Sale sale = new Sale(1, 3, now, 1, 0, shiftId, List.of(item), cash.pay(price));
        Sale unrelated = new Sale(2, 3, now, 2, 0, shiftId + 1, List.of(item), cash.pay(price));
        Sale card = new Sale(3, 3, now, 3, 0, shiftId, List.of(item), new CardPayment("demo-ref", true).pay(price));
        ReturnItem line = new ReturnItem(1, BigDecimal.ONE, refund, ZERO, false);
        Return returned = new Return(4, 3, now, 1, 2, "Test return", shiftId,
                List.of(line), cash.refund(refund, sale.getPayment().getPaymentId()));
        List<Transaction> transactions = List.of(sale, unrelated, card, returned);
        check(closed.calculateExpectedCash(transactions).compareTo(new BigDecimal("110")) == 0,
                "only this shift's net cash sale and cash refund affect the drawer");
        check(closed.calculateCashDifference(transactions).compareTo(BigDecimal.ONE) == 0, "calculates cash variance");
        failWith(BusinessCode.SHIFT_OPEN, () -> open.calculateCashDifference(transactions));
        failWith(BusinessCode.SHIFT_CLOSED, () -> closed.closeShift(ZERO, now));
        failWith(BusinessCode.INVALID_INPUT, () -> closed.calculateExpectedCash(List.of(sale, sale)));
    }

    private static void auditChecks(List<AuditLog> logs) {
        Set<String> ids = new HashSet<>();
        Set<AuditLog.Action> actions = new HashSet<>();
        for (AuditLog log : logs) {
            check(ids.add(log.getLogId()), "audit IDs are unique");
            actions.add(log.getAction());
        }
        check(actions.containsAll(List.of(AuditLog.Action.SETUP, AuditLog.Action.DETAILS, AuditLog.Action.SETTINGS,
                AuditLog.Action.ADD, AuditLog.Action.EDIT, AuditLog.Action.SALARY, AuditLog.Action.OPEN,
                AuditLog.Action.CLOSE, AuditLog.Action.PASSWORD, AuditLog.Action.DISABLE)), "important actions are audited");
        check(logs.size() == 12, "rejected commands add no audit entries");
    }

    private static Cashier cashier(String id, String username, BigDecimal salary) {
        return new Cashier(id, "Cashier", "010", "cashier@example.test", username, salary, HIRE_DATE, testPassword());
    }

    private static char[] testPassword() {
        return "test-only-value".toCharArray();
    }

    private static boolean cleared(char[] input) {
        for (char value : input) {
            if (value != 0) {
                return false;
            }
        }
        return true;
    }

    private static void failWith(BusinessCode code, Runnable action) {
        try {
            action.run();
        } catch (BusinessException error) {
            check(error.getBusinessCode() == code, "expected " + code + ", got " + error.getBusinessCode());
            return;
        }
        throw new AssertionError("Expected " + code);
    }

    private static void check(boolean condition, String label) {
        if (!condition) {
            throw new AssertionError(label);
        }
        passed++;
    }
}
