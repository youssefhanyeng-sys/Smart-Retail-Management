package persistence;

import java.io.IOException;


public interface DataStore {
    void save(AppState state) throws IOException;
    AppState load() throws IOException;
    boolean exists();

    /** A missing publication means first run. Corrupt data must propagate as a failure. */
    default AppState loadOrEmpty() throws IOException {
        return exists() ? load() : new AppState();
    }

}
