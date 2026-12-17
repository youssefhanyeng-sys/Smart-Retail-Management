package persistence;

import java.io.IOException;


public interface DataStore {
    void save(AppState state) throws IOException;
    AppState load() throws IOException;
    boolean exists();


}
