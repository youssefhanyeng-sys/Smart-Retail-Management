package persistence;

import Shifts.AuditLog;
import Shifts.Shift;
import Shifts.ShiftService;
import authentication_and_security.*;
import business_errors.BusinessException;
import payment.CashPayment;
import transaction.returns.Return;
import transaction.returns.ReturnItem;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.time.LocalDate;
import java.util.*;

import static business_errors.BusinessException.BusinessCode.*;
import static java.math.BigDecimal.*;

public final class ShiftPersistenceTest {
    private static final LocalDate DAY = LocalDate.of(2025, 1, 1);
    private static final BigDecimal OPENING = new BigDecimal("100.25");
    private static final BigDecimal CLOSING = new BigDecimal("91.25");

    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            var store = new FileDataStore(Path.of(args[1]));
            if ("close".equals(args[0])) recoverAndClose(store);
            else verifyClosed(store);
            return;
        }
        Path root = Files.createTempDirectory("coffee-shifts-");
        try {
            Path shop = root.resolve("shop");
            open(new FileDataStore(shop));
            for (String phase : List.of("close", "verify")) {
                var child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-ea", "-cp", System.getProperty("java.class.path"), ShiftPersistenceTest.class.getName(),
                        phase, shop.toString()).inheritIO().start();
                check(child.waitFor() == 0, "Restart failed during " + phase);
            }
            rejectCorruption(shop);
            migrate(root.resolve("legacy"));
            System.out.println("Shift persistence checks passed");
        } finally {
            try (var files = Files.walk(root)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static AppState fixture() {
        var state = AppStateSnapshotTest.historicalFixture(); // Cash sale of 10 on shift 1.
        state.addEmployee(new Cashier("1", "Cashier", "010", "c@example.test", "cashier",
                ZERO, DAY, "training-test".toCharArray()));
        state.addEmployee(new Manager("2", "Manager", "020", "m@example.test", "manager",
                ZERO, DAY, "manager-test".toCharArray()));
        return state;
    }

    private static AuthenticationService signIn(AppState state) {
        var auth = new AuthenticationService(new EmployeeManager(state));
        auth.login("cashier", "training-test".toCharArray());
        return auth;
    }

    private static void open(FileDataStore store) throws IOException {
        var state = fixture();
        var start = DAY.atStartOfDay().minusMinutes(10);
        state.addShift(new Shift("1", "1", TEN, start).closeShift(valueOf(20), start.plusMinutes(30)));
        var auth = signIn(state);
        var shift = new ShiftService(state, auth).openShift(auth.getCurrentEmployee(), OPENING);
        check(shift.getShiftId().equals("2"), "Shift ID");
        state.addTransaction(new Return(2, 1, shift.getStartTime(), 1, 2, "Damaged", 2,
                List.of(new ReturnItem(1, ONE, TEN, ZERO, false)), new CashPayment(TEN).refund(TEN, "ref")));
        store.save(state);
        check(store.load().getShifts().getLast().getStartTime().equals(shift.getStartTime()), "Exact start time");
    }

    private static void recoverAndClose(FileDataStore store) throws IOException {
        var coordinator = new StateCoordinator(store);
        var before = coordinator.getCurrentState();
        var auth = signIn(before);
        var service = new ShiftService(before, auth);
        var current = service.getActiveShift("1");
        check(current.getShiftId().equals("2") && current.getOpeningCash().equals(OPENING)
                && current.getClosingCash() == null && current.getEndTime() == null, "Recovered open shift");
        check(current.calculateExpectedCash(before.getTransactions()).compareTo(new BigDecimal("90.25")) == 0,
                "Refund belongs to the current drawer");
        check(before.getAuditLogs().size() == 1, "Loading replayed an audit");
        reject(SHIFT_OPEN, () -> service.openShift(auth.getCurrentEmployee(), ZERO));
        reject(ACCESS_DENIED, () -> service.getActiveShift("2"));
        try {
            TestUpdates.update(coordinator, state -> {
                var session = signIn(state);
                new ShiftService(state, session).closeShift(session.getCurrentEmployee(), ZERO);
                throw new IllegalStateException("abort");
            });
            throw new AssertionError("Failed close committed");
        } catch (IllegalStateException expected) {
            check("abort".equals(expected.getMessage()), "Unexpected rollback");
        }
        check(!store.load().getShifts().getLast().isClosed(), "Rollback lost active shift");
        var closed = TestUpdates.update(coordinator, state -> {
            var session = signIn(state);
            return new ShiftService(state, session).closeShift(session.getCurrentEmployee(), CLOSING);
        });
        check(!current.isClosed() && closed.getEndTime().equals(store.load().getShifts().getLast().getEndTime()),
                "Close isolation and timestamp");
        System.out.println("Fresh JVM recovered and closed open shift");
    }

    private static void verifyClosed(FileDataStore store) throws IOException {
        var state = new StateCoordinator(store).getCurrentState();
        var auth = signIn(state);
        var service = new ShiftService(state, auth);
        check(service.getActiveShift("1") == null, "Closed shift reopened");
        reject(NO_SHIFT, () -> service.closeShift(auth.getCurrentEmployee(), ZERO));
        var history = service.getShiftHistory("1");
        check(history.size() == 2 && history.getFirst().getWorkedMinutes() == 30, "History or duration lost");
        check(history.getFirst().calculateCashDifference(state.getTransactions()).signum() == 0, "Original sale");
        check(history.getLast().getClosingCash().equals(CLOSING)
                && history.getLast().calculateCashDifference(state.getTransactions()).compareTo(ONE) == 0,
                "Cash variance");
        check(state.getAuditLogs().stream().map(AuditLog::getAction).toList()
                .equals(List.of(AuditLog.Action.OPEN, AuditLog.Action.CLOSE)), "Duplicate or missing audit");
        check(service.openShift(auth.getCurrentEmployee(), ZERO).getShiftId().equals("3"), "Reused shift ID");
        var backup = store.recoverLastValidSnapshot();
        check(new ShiftService(backup, signIn(backup)).getActiveShift("1").getShiftId().equals("2"),
                "Backup lost open shift");
        System.out.println("Fresh JVM verified closed shift, cash, counters and backup");
    }

    private static void rejectCorruption(Path root) throws IOException {
        var store = new FileDataStore(root);
        Path dir = root.resolve("snapshots/1");
        var csv = new CsvFileHandler();
        var file = dir.resolve("shifts.csv");
        var original = csv.readRows(file);
        for (var change : List.of(Map.entry(1, "1"), Map.entry(2, "99"), Map.entry(2, "2"),
                Map.entry(4, "-1"), Map.entry(5, "2020-01-01T00:00"), Map.entry(6, "-1"),
                Map.entry(5, "\\N"), Map.entry(6, "\\N"))) {
            var row = new ArrayList<>(original.getLast());
            row.set(change.getKey(), change.getValue());
            csv.writeRows(file, List.of(original.getFirst(), original.get(1), row));
            refreshManifest(dir, "3");
            check(!store.validateFiles(dir), "Accepted invalid shift " + change);
        }
    }

    private static void migrate(Path root) throws IOException {
        var store = new FileDataStore(root);
        var state = fixture();
        state.addShift(new Shift());
        store.save(state);
        Path dir = root.resolve("snapshots/0");
        Files.writeString(dir.resolve("shifts.csv"), "position\r\n0\r\n");
        refreshManifest(dir, "2");
        var coordinator = new StateCoordinator(store);
        TestUpdates.update(coordinator, candidate -> {
            var auth = signIn(candidate);
            var shift = new ShiftService(candidate, auth).openShift(auth.getCurrentEmployee(), ZERO);
            check(shift.getShiftId().equals("2") && shift.calculateExpectedCash(candidate.getTransactions()).signum() == 0,
                    "Legacy cash counted in new drawer");
            return null;
        });
        check(store.load().getShifts().size() == 2 && store.recoverLastValidSnapshot().getShifts().size() == 1,
                "Version 2 migration");
    }

    private static void refreshManifest(Path dir, String schema) throws IOException {
        Path file = dir.resolve("manifest.properties");
        var manifest = BackupManager.readProperties(file);
        manifest.setProperty("schemaVersion", schema);
        SnapshotTables.dropTablesNewerThan(dir, manifest, Integer.parseInt(schema));
        manifest.setProperty("sha256.shifts.csv", BackupManager.sha256(dir.resolve("shifts.csv")));
        try (var writer = Files.newBufferedWriter(file)) { manifest.store(writer, null); }
        Path pointer = dir.getParent().getParent().resolve("current_snapshot.properties");
        var publication = BackupManager.readProperties(pointer);
        publication.setProperty("manifestHash", BackupManager.sha256(file));
        try (var writer = Files.newBufferedWriter(pointer)) { publication.store(writer, null); }
    }

    private static void reject(BusinessException.BusinessCode code, Runnable work) {
        try {
            work.run();
            throw new AssertionError("Expected " + code);
        } catch (BusinessException expected) {
            check(expected.getBusinessCode() == code, "Unexpected business error");
        }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
