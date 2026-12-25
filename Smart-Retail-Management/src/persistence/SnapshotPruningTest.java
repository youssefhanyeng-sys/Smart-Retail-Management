package persistence;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

/** Old snapshots and backups are removed after each save; the newest ones stay usable. */
public final class SnapshotPruningTest {
    public static void main(String[] args) throws Exception {
        Path folder = Files.createTempDirectory("coffee-prune-");
        try {
            FileDataStore store = new FileDataStore(folder);
            StateCoordinator state = new StateCoordinator(store);
            int saves = FileDataStore.KEEP_BACKUPS + 10;
            for (int i = 0; i < saves; i++) TestUpdates.update(state, data -> null);
            long snapshots;
            try (var entries = Files.list(folder.resolve("snapshots"))) {
                snapshots = entries.count();
            }
            check(snapshots == FileDataStore.KEEP_SNAPSHOTS, "Snapshots kept: " + snapshots);
            check(store.getBackupManager().listBackups().size() == FileDataStore.KEEP_BACKUPS, "Backups kept");
            check(store.load().getVersion() == saves, "Current snapshot loads");
            check(store.recoverLastValidSnapshot().getVersion() == saves - 1, "Newest backup restores");
            System.out.println("Snapshot pruning checks passed");
        } finally {
            try (var files = Files.walk(folder)) {
                for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
    }

    private static void check(boolean condition, String name) {
        if (!condition) throw new AssertionError("FAIL: " + name);
    }
}
