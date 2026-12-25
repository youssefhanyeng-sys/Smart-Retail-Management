package persistence;

import Setup.BusinessService;
import Setup.CoffeeShop;
import Setup.StoreSettings;
import Shifts.AuditLog;
import authentication_and_security.*;
import business_errors.BusinessException;
import util.IdGenerator;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.time.*;
import java.util.*;

import static java.math.BigDecimal.ZERO;

/** Standalone regression with a separate JVM for reloading and authenticating. */
public final class EmployeePersistenceTest {
    private static final String ORIGINAL = "fictional,training-secret-01";
    private static final String CHANGED = "new-test-secret-02";
    private static final LocalDate HIRED = LocalDate.of(2026, 1, 1);

    public static void main(String[] args) throws Exception {
        if (args.length == 1) {
            restart(Path.of(args[0]));
            return;
        }
        Path root = Files.createTempDirectory("coffee-staff-");
        try {
            Path shop = root.resolve("shop");
            create(shop);
            Process child = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                    "-ea", "-cp", System.getProperty("java.class.path"), EmployeePersistenceTest.class.getName(),
                    shop.toString()).inheritIO().start();
            check(child.waitFor() == 0, "Fresh JVM login failed");
            rejectCorruption(shop);
            migrate(root.resolve("legacy"));
            System.out.println("Employee persistence checks passed");
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static void create(Path root) throws IOException {
        StateCoordinator coordinator = new StateCoordinator(new FileDataStore(root));
        TestUpdates.update(coordinator, state -> {
            EmployeeManager employees = new EmployeeManager(state);
            var auth = new AuthenticationService(employees);
            var owner = new Owner("1", "Andrew, Owner", "010", "owner@example.test", "Owner",
                    ZERO, HIRED, ORIGINAL.toCharArray());
            new BusinessService(state, auth).configureBusiness(new CoffeeShop("1", "Cafe", "Cairo",
                    "010", "cafe@example.test", "", new StoreSettings("EGP", LocalTime.MIN, LocalTime.NOON)), owner);
            auth.login("owner", ORIGINAL.toCharArray());
            employees.addEmployee(owner, new Manager("2", "Manager", "020", "m@example.test", "manager",
                    ZERO, HIRED, ORIGINAL.toCharArray()));
            employees.addEmployee(owner, new Cashier("3", "Cashier", "030", "c@example.test", "cashier",
                    ZERO, HIRED, ORIGINAL.toCharArray()));
            employees.addEmployee(owner, new Barista("4", "Barista", "040", "b@example.test", "barista",
                    ZERO, HIRED, ORIGINAL.toCharArray()));
            return null;
        });
        var detached = coordinator.getCurrentState();
        TestUpdates.update(coordinator, state -> {
            var manager = new EmployeeManager(state);
            var auth = new AuthenticationService(manager);
            var owner = auth.login("owner", ORIGINAL.toCharArray());
            manager.changeSalary(owner, "2", new BigDecimal("456.70"));
            manager.deactivateEmployee(owner, "3");
            auth.changePassword(ORIGINAL.toCharArray(), CHANGED.toCharArray());
            return null;
        });
        check(detached.getEmployees().get(2).isActive(), "Shared employee status");
        check(detached.getEmployees().getFirst().verifyPassword(ORIGINAL.toCharArray()), "Shared password");
        try {
            TestUpdates.update(coordinator, state -> {
                var auth = new AuthenticationService(new EmployeeManager(state));
                auth.login("owner", CHANGED.toCharArray());
                auth.changePassword(CHANGED.toCharArray(), ORIGINAL.toCharArray());
                throw new IllegalStateException("abort");
            });
            throw new AssertionError("Failed change accepted");
        } catch (IllegalStateException expected) {
            check("abort".equals(expected.getMessage()), "Unexpected rollback");
        }
        check(coordinator.getCurrentState().getEmployees().getFirst().verifyPassword(CHANGED.toCharArray()),
                "Rollback changed the password");
        try (var files = Files.walk(root)) {
            for (Path file : files.filter(Files::isRegularFile).toList()) {
                String text = Files.readString(file);
                check(!text.contains(ORIGINAL) && !text.contains(CHANGED), "Plaintext in snapshot or backup");
                if (file.getFileName().toString().equals("employees.csv")) {
                    checkPermissions(file);
                    var rows = new CsvFileHandler().readRows(file);
                    check(rows.size() == 5 && !rows.get(2).getLast().equals(rows.get(3).getLast()), "Missing unique salts");
                }
            }
        }
    }

    private static void checkPermissions(Path file) throws IOException {
        var acl = Files.getFileAttributeView(file, AclFileAttributeView.class);
        if (acl != null) {
            for (var entry : acl.getAcl())
                check(entry.type() != AclEntryType.ALLOW || entry.principal().equals(acl.getOwner()),
                        "Unexpected employee file access: " + entry.principal());
        } else {
            check(Files.getPosixFilePermissions(file).equals(PosixFilePermissions.fromString("rw-------")),
                    "Employee file is not private");
        }
    }

    private static void restart(Path root) throws IOException {
        FileDataStore store = new FileDataStore(root);
        AppState state = new StateCoordinator(store).getCurrentState();
        var auth = new AuthenticationService(new EmployeeManager(state));
        check(!auth.checkPermission(Permission.PROCESS_SALE), "Session survived restart");
        rejectLogin(auth, "owner", ORIGINAL);
        var owner = auth.login(" OWNER ", CHANGED.toCharArray());
        check(owner instanceof Owner && owner.getFullName().equals("Andrew, Owner")
                && owner.getPhone().equals("010") && owner.getEmail().equals("owner@example.test")
                && owner.getHireDate().equals(HIRED) && auth.checkPermission(Permission.MANAGE_BUSINESS), "Owner");
        var manager = auth.login("manager", ORIGINAL.toCharArray());
        check(manager instanceof Manager && manager.getSalary().equals(new BigDecimal("456.70"))
                && !manager.hasPermission(Permission.EXPORT_DATA), "Manager");
        rejectLogin(auth, "cashier", ORIGINAL);
        check(state.getEmployees().get(2) instanceof Cashier && !state.getEmployees().get(2).isActive(), "Disabled cashier");
        check(auth.login("barista", ORIGINAL.toCharArray()) instanceof Barista
                && auth.checkPermission(Permission.PREPARE_ORDER) && !auth.checkPermission(Permission.VIEW_REPORTS), "Barista");
        check(state.getAuditLogs().size() == 7 && state.getAuditLogs().getLast().getAction() == AuditLog.Action.PASSWORD,
                "Audit history");
        check(state.nextId(IdGenerator.Category.EMPLOYEE) == 5 && state.nextId(IdGenerator.Category.AUDIT_LOG) == 8,
                "ID counters");
        var previous = store.recoverLastValidSnapshot();
        check(previous.getEmployees().get(2).isActive() && previous.getEmployees().getFirst()
                .verifyPassword(ORIGINAL.toCharArray()), "Backup credentials");
        System.out.println("Fresh JVM staff login passed");
    }

    private static void rejectLogin(AuthenticationService auth, String name, String password) {
        try {
            auth.login(name, password.toCharArray());
            throw new AssertionError("Invalid login accepted");
        } catch (BusinessException expected) {
            check(expected.getBusinessCode() == BusinessException.BusinessCode.INVALID_LOGIN, "Unexpected error");
        }
    }

    private static void rejectCorruption(Path root) throws IOException {
        FileDataStore store = new FileDataStore(root);
        Path dir = root.resolve("snapshots/2");
        Path file = dir.resolve("employees.csv");
        String original = Files.readString(file);
        for (String invalid : List.of(original.replace("pbkdf2-sha256$600000$", "pbkdf2-sha256$1$"),
                original.replaceFirst("600000\\$.", "600000\\$!"), original.replace(",OWNER,", ",UNKNOWN,"),
                original.replace(",manager,", ",owner,"), original.replace("2,MANAGER,", "1,MANAGER,"))) {
            check(!original.equals(invalid), "Corruption fixture");
            Files.writeString(file, invalid);
            updateManifest(dir, "employees.csv", false);
            check(!store.validateFiles(dir), "Invalid staff data accepted");
        }
    }

    private static void migrate(Path root) throws IOException {
        var store = new FileDataStore(root);
        AppState state = new AppState();
        state.addAuditLog(new AuditLog());
        store.save(state);
        Path dir = root.resolve("snapshots/0");
        Files.delete(dir.resolve("employees.csv"));
        Files.writeString(dir.resolve("shifts.csv"), "position\r\n");
        Files.writeString(dir.resolve("audit_logs.csv"), "position\r\n0\r\n");
        updateManifest(dir, "audit_logs.csv", true);
        var coordinator = new StateCoordinator(store);
        check(coordinator.getCurrentState().getEmployees().isEmpty(), "Unexpected legacy accounts");
        TestUpdates.update(coordinator, candidate -> null);
        check(store.load().getAuditLogs().size() == 1 && store.recoverLastValidSnapshot().getVersion() == 0,
                "Legacy snapshot migration");
    }

    private static void updateManifest(Path dir, String payload, boolean legacy) throws IOException {
        Path file = dir.resolve("manifest.properties");
        var manifest = BackupManager.readProperties(file);
        if (legacy) {
            manifest.setProperty("schemaVersion", "1");
            SnapshotTables.dropTablesNewerThan(dir, manifest, 1);
            manifest.setProperty("sha256.shifts.csv", BackupManager.sha256(dir.resolve("shifts.csv")));
            manifest.remove("sha256.employees.csv");
            manifest.remove("rows.employees.csv");
        }
        manifest.setProperty("sha256." + payload, BackupManager.sha256(dir.resolve(payload)));
        try (var writer = Files.newBufferedWriter(file)) { manifest.store(writer, null); }
        Path pointer = dir.getParent().getParent().resolve("current_snapshot.properties");
        var publication = BackupManager.readProperties(pointer);
        publication.setProperty("manifestHash", BackupManager.sha256(file));
        try (var writer = Files.newBufferedWriter(pointer)) { publication.store(writer, null); }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
