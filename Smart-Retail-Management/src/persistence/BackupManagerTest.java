package persistence;

import product.Category;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;

/** Small on-disk catalog fixture while FileDataStore's full schema is pending. */
public class BackupManagerTest {
    private static final CsvFileHandler CSV = new CsvFileHandler();

    public static void main(String[] args) throws IOException {
        Path root = Files.createTempDirectory("coffee-backup-test-");
        try {
            run(root.resolve("data"), root.resolve("backups"));
            System.out.println("Backup manager checks passed");
        } finally {
            List<Path> files;
            try (var paths = Files.walk(root)) {
                files = paths.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path file : files) Files.delete(file);
        }
    }

    private static void run(Path data, Path backups) throws IOException {
        BackupManager manager = new BackupManager(data, backups, BackupManagerTest::readCatalog);
        AppState live = new AppState();
        check(manager.listBackups().isEmpty(), "No backups on first run");
        reject(() -> manager.createBackup(live), "Missing publication");
        Path pointer = data.resolve("current_snapshot.properties");
        Path first = publish(data, 0, "قهوة");
        Path old = manager.createBackup(live);
        check(Files.mismatch(first.resolve("categories.csv"), old.resolve("categories.csv")) == -1,
                "Exact CSV copy");
        check(Files.mismatch(first.resolve("manifest.properties"), old.resolve("manifest.properties")) == -1,
                "Exact manifest copy");
        Path second = publish(data, 1, "Tea");
        reject(() -> manager.createBackup(live), "Stale committed version");
        live.incrementVersion();
        Path recent = manager.createBackup(live);
        check(manager.listBackups().equals(List.of(old, recent)), "Oldest first");
        String before = Files.readString(pointer);
        AppState candidate = manager.restoreBackup(old);
        check(candidate.getVersion() == 0 && candidate.getCategories().get(0).getName().equals("قهوة"),
                "Load older snapshot from backup");
        candidate.getCategories().get(0).rename("Changed");
        check(manager.restoreBackup(old).getCategories().get(0).getName().equals("قهوة"), "Fresh candidate");
        check(before.equals(Files.readString(pointer)) && live.getVersion() == 1, "Restore is never publication");
        reject(() -> manager.restoreBackup(first), "Live directory outside backup root");
        Files.createDirectory(backups.resolve(".pending-abandoned"));
        Files.writeString(recent.resolve("categories.csv"), "corrupt");
        reject(() -> manager.restoreBackup(recent), "Corrupt backup");
        check(manager.listBackups().equals(List.of(old)), "Skip corrupt and partial backups");

        BackupManager broken = new BackupManager(data, backups, path -> {
            throw new IOException("Injected failure after copy");
        });
        reject(() -> broken.createBackup(live), "Candidate load failure");
        BackupManager invalid = new BackupManager(data, backups, path -> {
            AppState state = readCatalog(path);
            state.addCategory(new Category("C", "Duplicate", ""));
            return state;
        });
        reject(() -> invalid.createBackup(live), "Invalid state with valid file checksums");
        BackupManager changed = new BackupManager(data, backups, path -> {
            Files.writeString(pointer, "snapshotVersion=2");
            return readCatalog(path);
        });
        reject(() -> changed.createBackup(live), "Publication changed during copy");
        Files.writeString(pointer, before);
        try (var entries = Files.list(backups)) {
            check(entries.count() == 3, "Failed copies leave no staging folders");
        }
        Files.writeString(second.resolve("extra.csv"), "unexpected");
        reject(() -> manager.createBackup(live), "Unlisted payload");
        Files.delete(second.resolve("extra.csv"));
        Files.writeString(second.resolve("categories.csv"), "corrupt");
        reject(() -> manager.createBackup(live), "Checksum mismatch in published snapshot");
        Files.delete(second.resolve("categories.csv"));
        reject(() -> manager.createBackup(live), "Missing payload");
        check(manager.restoreBackup(old).getVersion() == 0, "Recovery independent of damaged source");
        Files.writeString(old.resolve("manifest.properties"), "\nchanged=true", java.nio.file.StandardOpenOption.APPEND);
        reject(() -> manager.restoreBackup(old), "Manifest corruption");
        check(manager.listBackups().isEmpty(), "No usable backups");
    }

    private static Path publish(Path data, long version, String category) throws IOException {
        Path dir = Files.createDirectories(data.resolve("snapshots").resolve(Long.toString(version)));
        Path csv = dir.resolve("categories.csv");
        CSV.writeRows(csv, List.of(List.of("id", "name"), List.of("C", category)));
        Path business = Files.writeString(dir.resolve("business.properties"), "version=" + version);
        Files.writeString(dir.resolve("manifest.properties"), "schemaVersion=1\nsnapshotVersion=" + version
                + "\nsha256.categories.csv=" + BackupManager.sha256(csv)
                + "\nsha256.business.properties=" + BackupManager.sha256(business));
        Files.writeString(data.resolve("current_snapshot.properties"), "snapshotVersion=" + version);
        return dir;
    }

    private static AppState readCatalog(Path dir) throws IOException {
        var rows = CSV.readRows(dir.resolve("categories.csv"));
        AppState state = new AppState();
        if (Files.readString(dir.resolve("business.properties")).equals("version=1")) state.incrementVersion();
        for (var row : rows.subList(1, rows.size())) {
            state.addCategory(new Category(row.get(0), row.get(1), ""));
        }
        return state;
    }

    @FunctionalInterface
    private interface Operation {
        void run() throws IOException;
    }

    private static void reject(Operation operation, String description) {
        try {
            operation.run();
            throw new AssertionError(description);
        } catch (IOException expected) {
            // The operation must report a failure instead of publishing a partial backup.
        }
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
