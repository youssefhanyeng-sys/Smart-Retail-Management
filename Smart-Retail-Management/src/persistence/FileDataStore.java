package persistence;

import java.io.IOException;

public class FileDataStore implements DataStore {

    @Override
    public void save(AppState state) throws IOException {

    }

    @Override
    public AppState load() throws IOException {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public boolean exists() {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
