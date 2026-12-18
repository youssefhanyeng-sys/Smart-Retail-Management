package ui.gui;

import authentication_and_security.Permission;
import authentication_and_security.AuthenticationService;
import business_errors.BusinessException;

import javax.swing.SwingUtilities;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

import static authentication_and_security.Permission.*;

/** Navigation checks supplement, but cannot replace, authorization inside services. */
public final class ScreenController {
    public enum Screen {
        SETUP, HOME, MENU, TABLES, LOGIN,
        OWNER(MANAGE_BUSINESS), POS(PROCESS_SALE), CUSTOMERS(PROCESS_SALE),
        KITCHEN(PREPARE_ORDER), RECEIPTS(PROCESS_SALE), REPORTS(VIEW_REPORTS),
        MANAGEMENT(MANAGE_BUSINESS), PRODUCTS(MANAGE_PRODUCTS), INVENTORY(MANAGE_INVENTORY),
        EMPLOYEES(MANAGE_EMPLOYEES), SUPPLIERS(MANAGE_SUPPLIERS), PURCHASES(RECORD_PURCHASE),
        EXPENSES(MANAGE_EXPENSES), RETURNS(PROCESS_REFUND), ORDERS(PROCESS_SALE),
        SETTINGS(MANAGE_BUSINESS), SHIFTS(MANAGE_EMPLOYEES);

        private final Permission permission;
        Screen() { this(null); }
        Screen(Permission permission) { this.permission = permission; }

        static Screen parse(String name) {
            if (name == null) return null;
            try {
                return valueOf(name.strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                return null;
            }
        }
    }

    /** Navigation uses the same permission decisions as the business services. */
    public interface Session {
        boolean signedIn();
        boolean allows(Permission permission);
        void logout();

        Session GUEST = new Session() {
            public boolean signedIn() { return false; }
            public boolean allows(Permission permission) { return false; }
            public void logout() { }
        };
    }

    private final EnumMap<Screen, Runnable> screens = new EnumMap<>(Screen.class);
    private final Session session;
    private final Consumer<String> errors;
    private boolean firstRun;
    private boolean configured;
    private boolean closed;
    private Screen current;
    private boolean signingIn;
    private long navigationVersion;

    public static ScreenController staff(AuthenticationService auth, Consumer<String> errors) {
        Objects.requireNonNull(auth);
        return new ScreenController(false, true, new Session() {
            public boolean signedIn() {
                try {
                    auth.getCurrentEmployee();
                    return true;
                } catch (BusinessException ex) {
                    if (ex.getBusinessCode() == BusinessException.BusinessCode.SESSION_REQUIRED) return false;
                    throw ex;
                }
            }
            public boolean allows(Permission permission) { return auth.checkPermission(permission); }
            public void logout() { auth.logout(); }
        }, errors);
    }

    public void logout() {
        requireEdt();
        if (closed) return;
        session.logout();
        display(Screen.HOME);
    }

    // Used only by the standalone in-memory training window.
    static ScreenController training(Consumer<String> errors) {
        return new ScreenController(false, true, new Session() {
            private boolean active = true;
            public boolean signedIn() { return active; }
            public boolean allows(Permission permission) {
                return active && (permission == PROCESS_SALE || permission == PREPARE_ORDER
                        || permission == PROCESS_REFUND || permission == VIEW_REPORTS || permission == EXPORT_DATA);
            }
            public void logout() { active = false; }
        }, errors);
    }

    public ScreenController(boolean firstRun, boolean configured, Session session, Consumer<String> errors) {
        if (firstRun && configured) throw new IllegalArgumentException("Inconsistent startup state");
        this.firstRun = firstRun;
        this.configured = configured;
        this.session = Objects.requireNonNull(session);
        this.errors = Objects.requireNonNull(errors);
    }

    public void register(Screen screen, Runnable displayAndRefresh) {
        requireEdt();
        if (closed || screens.putIfAbsent(screen, Objects.requireNonNull(displayAndRefresh)) != null)
            throw new IllegalStateException("Cannot register screen " + screen);
    }

    public boolean checkAccess(String name) {
        return checkAccess(Screen.parse(name));
    }

    private boolean checkAccess(Screen screen) {
        requireEdt();
        if (closed || screen == null || !screens.containsKey(screen)) return false;
        if (firstRun) return screen == Screen.SETUP && !session.signedIn();
        if (screen == Screen.HOME) return true;
        if (!configured) return false;
        return switch (screen) {
            case SETUP -> false;
            case LOGIN -> signingIn || !session.signedIn();
            case MENU, TABLES -> true;
            default -> screen.permission != null && allows(screen.permission);
        };
    }

    boolean allows(Permission permission) {
        requireEdt();
        return configured && !closed && !signingIn && session.signedIn() && session.allows(permission);
    }

    // AuthenticationService sets its session on a worker thread. Keep staff routes locked
    // until Swing accepts the result for the same visit to the login screen.
    long beginLogin() {
        requireEdt();
        if (signingIn || current != Screen.LOGIN || !checkAccess(Screen.LOGIN))
            throw new IllegalStateException("Login is unavailable");
        signingIn = true;
        return navigationVersion;
    }

    boolean finishLogin(long visit) {
        requireEdt();
        signingIn = false;
        if (!closed && current == Screen.LOGIN && visit == navigationVersion) return true;
        session.logout();
        return false;
    }

    public void navigateTo(String name) {
        onEdt(() -> {
            if (closed) return;
            Screen target = Screen.parse(name);
            if (!checkAccess(target)) {
                if (current != null && !checkAccess(current)) display(Screen.HOME);
                showError("This screen is unavailable. Check your access or choose another screen.");
                return;
            }
            display(target);
        });
    }

    private void display(Screen screen) {
        if (!checkAccess(screen)) return;
        current = screen;
        navigationVersion++;
        screens.get(screen).run();
    }

    public void start() {
        requireEdt();
        if (!screens.containsKey(Screen.HOME) || (firstRun && !screens.containsKey(Screen.SETUP)))
            throw new IllegalStateException("Startup screens are missing");
        display(firstRun ? Screen.SETUP : Screen.HOME);
    }

    void setupSaved() {
        requireEdt();
        if (closed || !firstRun) return;
        firstRun = false;
        configured = true;
        display(Screen.HOME);
    }

    public void refreshCurrentScreen() {
        onEdt(() -> {
            if (!closed && current != null) navigateTo(current.name());
        });
    }

    public Screen currentScreen() {
        requireEdt();
        return current;
    }

    /** Pass user-facing guidance only, never exception details or credentials. */
    public void showError(String message) {
        onEdt(() -> {
            if (!closed) errors.accept(message == null || message.isBlank()
                    ? "Unable to complete that action. Please retry." : message);
        });
    }

    public void close() {
        requireEdt();
        if (closed) return;
        closed = true;
        current = null;
        screens.clear();
        if (session.signedIn()) session.logout();
    }

    private static void onEdt(Runnable task) {
        if (SwingUtilities.isEventDispatchThread()) task.run();
        else SwingUtilities.invokeLater(task);
    }

    private static void requireEdt() {
        if (!SwingUtilities.isEventDispatchThread())
            throw new IllegalStateException("Use the Swing event dispatch thread");
    }
}
