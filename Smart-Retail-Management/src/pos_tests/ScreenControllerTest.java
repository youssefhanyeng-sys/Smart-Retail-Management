package pos_tests;

import authentication_and_security.Permission;
import ui.gui.ScreenController;
import ui.gui.ScreenController.Screen;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.List;

public class ScreenControllerTest {
    private static final class Staff implements ScreenController.Session {
        boolean signedIn;
        Permission permission;
        int logouts;

        public boolean signedIn() { return signedIn; }
        public boolean allows(Permission required) { return required == permission; }
        public void logout() { signedIn = false; logouts++; }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        Staff staff = new Staff();
        List<String> events = new ArrayList<>();
        ScreenController controller = new ScreenController(false, true, staff, message -> {
            check(SwingUtilities.isEventDispatchThread(), "Off-thread error");
            events.add("error");
        });
        SwingUtilities.invokeAndWait(() -> {
            for (Screen screen : Screen.values()) {
                controller.register(screen, () -> {
                    check(SwingUtilities.isEventDispatchThread(), "Off-thread display");
                    events.add(screen.name());
                });
            }
            controller.start();
            for (Screen screen : Screen.values()) {
                boolean allowed = switch (screen) {
                    case HOME, MENU, TABLES, LOGIN -> true;
                    default -> false;
                };
                check(controller.checkAccess(screen.name()) == allowed, "Guest access to " + screen);
            }
            controller.navigateTo(null);
            controller.navigateTo("unknown");
            controller.navigateTo("pos");
            check(controller.currentScreen() == Screen.HOME, "Denied route changed screen");
            check(events.equals(List.of("HOME", "error", "error", "error")), "Missing denial");
            staff.signedIn = true;
            staff.permission = Permission.PROCESS_SALE;
            check(!controller.checkAccess("login"), "Login while signed in");
            check(!controller.checkAccess("kitchen"), "Cashier kitchen access");
            controller.navigateTo(" pos ");
            check(controller.currentScreen() == Screen.POS, "Cashier access");
            staff.permission = Permission.PREPARE_ORDER;
            controller.refreshCurrentScreen();
            check(controller.currentScreen() == Screen.HOME, "Revoked permission kept POS visible");
            controller.navigateTo("kitchen");
            check(controller.currentScreen() == Screen.KITCHEN, "Kitchen access");
            events.clear();

            ScreenController missing = new ScreenController(false, false, ScreenController.Session.GUEST,
                    events::add);
            missing.register(Screen.HOME, () -> {});
            missing.register(Screen.SETUP, () -> {});
            missing.register(Screen.MENU, () -> {});
            missing.start();
            check(!missing.checkAccess("setup") && !missing.checkAccess("menu"), "Missing settings");
            ScreenController fresh = new ScreenController(true, false, ScreenController.Session.GUEST,
                    events::add);
            fresh.register(Screen.HOME, () -> {});
            fresh.register(Screen.SETUP, () -> {});
            fresh.start();
            check(fresh.currentScreen() == Screen.SETUP && !fresh.checkAccess("home"), "Setup required");
            check(!controller.checkAccess("settings"), "Barista settings access");
        });
        controller.navigateTo("menu");
        controller.refreshCurrentScreen();
        controller.showError("Try again");
        SwingUtilities.invokeAndWait(() -> {
            check(events.equals(List.of("MENU", "MENU", "error")), "Wrong dispatch order " + events);
            controller.close();
            controller.close();
            controller.navigateTo("home");
            check(controller.currentScreen() == null && staff.logouts == 1, "Session cleanup");
            check(events.size() == 3 && !controller.checkAccess("menu"), "Closed screen reopened");
        });
        System.out.println("Screen controller checks passed");
    }
}
