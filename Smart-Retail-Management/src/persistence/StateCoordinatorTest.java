package persistence;

import inventory.MeasurementUnit;
import inventory.MovementType;
import inventory.StockBatch;
import inventory.StockItem;
import inventory.StockMovement;
import product.Category;
import util.IdGenerator;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static java.math.BigDecimal.ONE;
import static java.math.BigDecimal.ZERO;
import static java.util.concurrent.TimeUnit.SECONDS;

public class StateCoordinatorTest {
    private static final String DAY = "2026-12-18";

    public static void main(String[] args) throws Exception {
        isolationAndRollback();
        lockingDuringSave();
        versionOverflow();
        Path root = Files.createTempDirectory("coffee-coordinator-");
        try {
            diskRollback(root.resolve("rollback"));
            lastItemRace(root.resolve("race"));
            staleWriter(root.resolve("stale"));
        } finally {
            List<Path> paths;
            try (var files = Files.walk(root)) {
                paths = files.sorted(Comparator.reverseOrder()).toList();
            }
            for (Path file : paths) Files.delete(file);
        }
        System.out.println("StateCoordinator checks passed");
    }

    /** Deliberately retains references to check both sides of the storage boundary. */
    private static class MemoryStore implements DataStore {
        AppState saved;
        int writes;

        public boolean exists() { return saved != null; }
        public AppState load() { return saved; }
        public void save(AppState state) throws IOException {
            writes++;
            saved = state;
        }
    }

    private static void isolationAndRollback() throws IOException {
        MemoryStore store = new MemoryStore();
        store.saved = new AppState();
        store.saved.addCategory(new Category("C", "Coffee", ""));
        StateCoordinator coordinator = new StateCoordinator(store);
        store.saved.getCategories().get(0).rename("External edit");
        check(name(coordinator).equals("Coffee"), "Constructor leaked the loaded state");

        Category result = TestUpdates.update(coordinator, state -> {
            Category c = state.getCategories().get(0);
            c.rename("Drinks");
            return c;
        });
        check(store.writes == 1 && store.saved.getVersion() == 1, "One save and one version increment");
        result.rename("Returned object");
        coordinator.getCurrentState().getCategories().get(0).rename("Reader edit");
        check(store.saved.getCategories().get(0).getName().equals("Drinks"), "Returned objects escaped into storage");
        store.saved.getCategories().get(0).rename("Store edit");
        check(name(coordinator).equals("Drinks"), "Published data escaped");

        expect(IllegalArgumentException.class, () -> TestUpdates.update(coordinator, state -> {
            state.getCategories().get(0).rename("Discard");
            state.nextId(IdGenerator.Category.ORDER);
            throw new IllegalArgumentException("Command failed");
        }));
        expect(IllegalStateException.class, () -> TestUpdates.update(coordinator, state -> {
            state.addCategory(new Category("C", "Duplicate", ""));
            return null;
        }));
        expect(IllegalStateException.class, () -> TestUpdates.update(coordinator, state -> {
            state.incrementVersion();
            return null;
        }));
        MemoryStore otherStore = new MemoryStore();
        otherStore.saved = new AppState();
        StateCoordinator shared = new StateCoordinator(otherStore);
        AppState late = shared.startChange();
        TestUpdates.update(shared, state -> state.nextOrderNumber(DAY));
        expect(IllegalStateException.class, () -> shared.saveChange(late));
        check(otherStore.writes == 1, "A copy older than the last save must be refused");
        check(store.writes == 1 && coordinator.getCurrentState().getVersion() == 1, "Failed commands reached save");
        check(name(coordinator).equals("Drinks") && coordinator.getCurrentState().getIdCounters().isEmpty()
                && coordinator.getCurrentState().getReceiptCounters().isEmpty(), "Failed command changed the state");
        check(TestUpdates.update(coordinator, state -> state.nextOrderNumber(DAY)) == 1, "Lock leaked after rollback");
    }

    private static String name(StateCoordinator coordinator) {
        return coordinator.getCurrentState().getCategories().get(0).getName();
    }

    private static void lockingDuringSave() throws Exception {
        CountDownLatch saving = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch attempting = new CountDownLatch(1);
        CountDownLatch entered = new CountDownLatch(1);
        MemoryStore store = new MemoryStore() {
            @Override public void save(AppState state) throws IOException {
                if (state.getVersion() == 1) {
                    saving.countDown();
                    await(release);
                }
                super.save(state);
            }
        };
        StateCoordinator coordinator = new StateCoordinator(store);
        try (var pool = Executors.newFixedThreadPool(3)) {
            Future<Integer> first = pool.submit(() -> TestUpdates.update(coordinator, state -> state.nextOrderNumber(DAY)));
            try {
                await(saving);
                Future<Integer> second = pool.submit(() -> {
                    attempting.countDown();
                    return TestUpdates.update(coordinator, state -> {
                        entered.countDown();
                        return state.nextOrderNumber(DAY);
                    });
                });
                await(attempting);
                AppState visible = pool.submit(coordinator::getCurrentState).get(5, SECONDS);
                check(visible.getVersion() == 0 && visible.getOrderCounters().isEmpty(), "Unpublished changes visible");
                check(!entered.await(150, TimeUnit.MILLISECONDS), "Two writers entered together");
                check(!first.isDone(), "Result returned before save completed");
                release.countDown();
                check(first.get(5, SECONDS) == 1 && second.get(5, SECONDS) == 2, "Lost update");
                check(store.writes == 2 && store.saved.getVersion() == 2, "Wrong number of saves");
            } finally {
                release.countDown();
            }
        }
    }

    private static void versionOverflow() throws IOException {
        MemoryStore store = new MemoryStore();
        store.saved = AppState.restoreCounters(Long.MAX_VALUE, Map.of(), Map.of(), Map.of());
        StateCoordinator coordinator = new StateCoordinator(store);
        expect(ArithmeticException.class, () -> TestUpdates.update(coordinator, state -> state.nextOrderNumber(DAY)));
        check(store.writes == 0 && coordinator.getCurrentState().getVersion() == Long.MAX_VALUE, "Version wrapped");
    }

    private static void diskRollback(Path root) throws IOException {
        FileDataStore store = new FileDataStore(root);
        StateCoordinator coordinator = new StateCoordinator(store);
        check(!store.exists(), "Opening a fresh store should not save");
        TestUpdates.update(coordinator, state -> {
            state.addCategory(new Category("C", "Coffee", ""));
            return null;
        });
        Path blocked = Files.writeString(root.resolve("backups"), "Block backup directory creation");
        expect(IOException.class, () -> TestUpdates.update(coordinator, state -> {
            state.getCategories().get(0).rename("Discarded");
            state.nextId(IdGenerator.Category.ORDER);
            return state.nextReceiptNumber(DAY);
        }));
        check(name(coordinator).equals("Coffee") && coordinator.getCurrentState().getVersion() == 1,
                "Save failure published in memory");
        StateCoordinator restarted = new StateCoordinator(new FileDataStore(root));
        check(name(restarted).equals("Coffee") && restarted.getCurrentState().getVersion() == 1,
                "Save failure changed disk");
        Files.delete(blocked);
        int next = TestUpdates.update(coordinator, state -> {
            check(state.nextReceiptNumber(DAY) == 1, "Failed save consumed a receipt number");
            return state.nextId(IdGenerator.Category.ORDER);
        });
        check(next == 1 && store.load().getVersion() == 2, "Retry after failed save");
        check(store.recoverLastValidSnapshot().getVersion() == 1, "Missing previous commit backup");
        Files.writeString(root.resolve("snapshots/2/categories.csv"), "broken");
        expect(IOException.class, () -> new StateCoordinator(new FileDataStore(root)));
    }

    private static void lastItemRace(Path root) throws Exception {
        StateCoordinator coordinator = new StateCoordinator(new FileDataStore(root));
        TestUpdates.update(coordinator, state -> {
            state.addStockItem(new StockItem("S", "Cup", MeasurementUnit.PIECE, ZERO, ONE, false));
            state.addBatch(new StockBatch("B", "S", null, ONE, ONE, LocalDate.parse(DAY), null));
            return null;
        });
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<Boolean> checkout = () -> {
            start.await(5, SECONDS);
            return TestUpdates.update(coordinator, state -> {
                StockBatch batch = state.getBatches().get(0);
                if (batch.getRemainingQuantity().signum() == 0) throw new SoldOut();
                batch.deduct(ONE);
                state.addStockMovement(new StockMovement("1", "B", "1", "1", "1", MovementType.SALE,
                        ONE.negate(), ONE, LocalDate.parse(DAY).atStartOfDay(), "Sale"));
                return true;
            });
        };
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<Boolean> a = pool.submit(checkout);
            Future<Boolean> b = pool.submit(checkout);
            check(succeeded(a) != succeeded(b), "Exactly one checkout must succeed");
        }
        AppState saved = new FileDataStore(root).load();
        check(saved.getBatches().get(0).getRemainingQuantity().signum() == 0
                && saved.getStockMovements().size() == 1 && saved.getVersion() == 2, "Oversold or lost stock");
    }

    private static final class SoldOut extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }

    private static boolean succeeded(Future<Boolean> result) throws Exception {
        try {
            return result.get(10, SECONDS);
        } catch (ExecutionException failure) {
            if (failure.getCause() instanceof SoldOut) return false;
            throw failure;
        }
    }

    private static void staleWriter(Path root) throws IOException {
        StateCoordinator first = new StateCoordinator(new FileDataStore(root));
        StateCoordinator other = new StateCoordinator(new FileDataStore(root));
        TestUpdates.update(first, state -> state.nextOrderNumber(DAY));
        expect(IOException.class, () -> TestUpdates.update(other, state -> state.nextReceiptNumber(DAY)));
        check(other.getCurrentState().getVersion() == 0 && new FileDataStore(root).load().getReceiptCounters().isEmpty(),
                "Stale writer overwrote committed work");
    }

    private static void await(CountDownLatch latch) throws IOException {
        try {
            if (!latch.await(10, SECONDS)) throw new IOException("Thread synchronization timed out");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException(interrupted);
        }
    }

    @FunctionalInterface
    private interface Action { void run() throws IOException; }

    private static void expect(Class<? extends Exception> type, Action action) throws IOException {
        try {
            action.run();
            throw new AssertionError("Expected " + type.getSimpleName());
        } catch (IOException | RuntimeException failure) {
            if (!type.isInstance(failure)) throw failure;
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
