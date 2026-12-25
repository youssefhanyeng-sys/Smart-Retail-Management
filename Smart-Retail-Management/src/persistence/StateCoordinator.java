package persistence;

import java.io.IOException;

/**
 * Keeps the last saved shop data and saves every change to it.
 *
 * <p>Every change is made in the same three steps:</p>
 * <pre>
 * synchronized (state) {                      // one change at a time
 *     AppState data = state.startChange();    // 1. take a private copy
 *     data.addCustomer(customer);             // 2. change the copy
 *     state.saveChange(data);                 // 3. check it and save it
 * }
 * </pre>
 *
 * <p>When step 2 or 3 throws an exception, the copy is simply forgotten and the
 * shop keeps the data it had before.</p>
 */
public final class StateCoordinator {
    private final DataStore dataStore;
    private volatile AppState currentState;

    public StateCoordinator(DataStore dataStore) throws IOException {
        if (dataStore == null) {
            throw new NullPointerException("A data store is required");
        }
        this.dataStore = dataStore;
        AppState loaded = dataStore.loadOrEmpty();
        if (loaded == null || !loaded.validateReferences()) {
            throw new IOException("Invalid initial application state");
        }
        currentState = loaded.createSnapshot();
    }

    /** A copy of the saved data for reading. Changing it does not change the shop. */
    public AppState getCurrentState() {
        return currentState.createSnapshot();
    }

    /** Step 1: a private copy of the shop's data to work on. */
    public synchronized AppState startChange() {
        return currentState.createSnapshot();
    }

    /** Step 3: checks the changed copy, writes it to disk and makes it the current data. */
    public synchronized void saveChange(AppState changed) throws IOException {
        if (changed.getVersion() != currentState.getVersion()) {
            throw new IllegalStateException("The shop data was changed by someone else. Try again.");
        }
        if (!changed.validateReferences()) {
            throw new IllegalStateException("Update would leave invalid references or balances");
        }
        // Copy again, so objects the caller still holds cannot change the saved data.
        AppState next = changed.createSnapshot();
        next.incrementVersion();
        dataStore.save(next.createSnapshot());
        currentState = next;
    }
}
