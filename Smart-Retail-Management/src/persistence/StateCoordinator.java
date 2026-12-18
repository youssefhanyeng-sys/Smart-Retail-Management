package persistence;

import java.io.IOException;
import java.util.Objects;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Share one coordinator across the shop's services. Published states are never
 * mutated, so readers can snapshot the last commit while a writer is saving.
 */
public final class StateCoordinator {
    private final DataStore dataStore;
    private final ReentrantLock writeLock = new ReentrantLock();
    private volatile AppState currentState;

    public StateCoordinator(DataStore dataStore) throws IOException {
        this.dataStore = Objects.requireNonNull(dataStore);
        AppState loaded = dataStore.loadOrEmpty();
        if (loaded == null || !loaded.validateReferences()) {
            throw new IOException("Invalid initial application state");
        }
        currentState = loaded.createSnapshot();
    }

    public AppState getCurrentState() {
        return currentState.createSnapshot();
    }

    /**
     * Run a synchronous command against a private working copy. Helpers should
     * use that copy directly. External side effects cannot be rolled back here.
     */
    public <T> T update(Function<AppState, T> work) throws IOException {
        Objects.requireNonNull(work, "Update command is required");
        if (writeLock.isHeldByCurrentThread()) {
            throw new IllegalStateException("Nested updates are not allowed");
        }
        writeLock.lock();
        try {
            AppState candidate = currentState.createSnapshot();
            T result = work.apply(candidate);
            commit(candidate);
            return result;
        } finally {
            // Rollback is automatic: on failure the local candidate is discarded.
            writeLock.unlock();
        }
    }

    private void commit(AppState candidate) throws IOException {
        if (candidate.getVersion() != currentState.getVersion()) {
            throw new IllegalStateException("Only the coordinator may change the version");
        }
        if (!candidate.validateReferences()) {
            throw new IllegalStateException("Update would leave invalid references or balances");
        }
        // Detach any objects retained by the command, including its return value.
        AppState next = candidate.createSnapshot();
        next.incrementVersion();
        // A store may retain its argument. Prepare both copies before doing any I/O.
        dataStore.save(next.createSnapshot());
        currentState = next;
    }
}
