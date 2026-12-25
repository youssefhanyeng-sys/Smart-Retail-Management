package persistence;

import java.io.IOException;
import java.util.function.Function;

/** Used only by the tests: runs one change on the shop data in a single call. */
public final class TestUpdates {
    private TestUpdates() { }

    public static <T> T update(StateCoordinator state, Function<AppState, T> change) throws IOException {
        synchronized (state) {
            AppState data = state.startChange();
            T result = change.apply(data);
            state.saveChange(data);
            return result;
        }
    }
}
