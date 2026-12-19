package ui.gui;

import authentication_and_security.*;
import persistence.AppState;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import static java.math.BigDecimal.ZERO;

public final class LoginScreenTest {
    private static LoginScreen login;
    private static ScreenController controller;
    private static JTextField name;
    private static JPasswordField password;
    private static JButton submit;
    private static JLabel message;

    public static void main(String[] args) throws Exception {
        var state = new AppState();
        var auth = new AuthenticationService(new EmployeeManager(state));
        String secret = UUID.randomUUID().toString();
        var day = LocalDate.now();
        state.addEmployee(new Owner("1", "Owner", "01", "o@example.test", "owner", ZERO, day, secret.toCharArray()));
        state.addEmployee(new Manager("2", "Manager", "02", "m@example.test", "manager", ZERO, day, secret.toCharArray()));
        state.addEmployee(new Cashier("3", "Cashier", "03", "c@example.test", "cashier", ZERO, day, secret.toCharArray()));
        state.addEmployee(new Barista("4", "Barista", "04", "b@example.test", "barista", ZERO, day, secret.toCharArray()));
        SwingUtilities.invokeAndWait(() -> {
            controller = ScreenController.staff(auth, error -> { throw new AssertionError(error); });
            login = new LoginScreen(auth, controller);
            JPanel form = (JPanel) login.getComponent(0);
            name = (JTextField) form.getComponent(1);
            password = (JPasswordField) form.getComponent(3);
            submit = (JButton) form.getComponent(4);
            message = (JLabel) form.getComponent(5);
            for (Screen screen : new Screen[]{Screen.HOME, Screen.OWNER, Screen.TODAY, Screen.REPORTS, Screen.POS, Screen.KITCHEN})
                controller.register(screen, () -> {});
            controller.register(Screen.LOGIN, login::clearFields);
            controller.start();
            assert !controller.checkAccess("reports");
        });
        attempt("unknown", secret, Screen.LOGIN);
        attempt("owner", "invalid", Screen.LOGIN);
        attempt(" OWNER ", secret, Screen.TODAY);
        attempt("manager", secret, Screen.TODAY);
        attempt("cashier", secret, Screen.POS);
        attempt("barista", secret, Screen.KITCHEN);
        SwingUtilities.invokeAndWait(() -> {
            controller.navigateTo("login");
            name.setText("owner");
            password.setText(secret);
            login.submitLogin();
            controller.navigateTo("home");
            assert !controller.checkAccess("owner");
            controller.navigateTo("login");
        });
        awaitCompletion();
        SwingUtilities.invokeAndWait(() -> {
            assert controller.currentScreen() == Screen.LOGIN && controller.checkAccess("login");
            controller.close();
        });
        System.out.println("Staff login and permissions passed");
    }

    private static void attempt(String user, String secret, Screen expected) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            controller.navigateTo("login");
            name.setText(user);
            password.setText(secret);
            password.postActionEvent();
            login.submitLogin();
            assert !submit.isEnabled() && password.getPassword().length == 0;
        });
        awaitCompletion();
        SwingUtilities.invokeAndWait(() -> {
            assert controller.currentScreen() == expected : user;
            if (expected == Screen.LOGIN) {
                assert message.getText().equals("Sign-in failed. Please try again.");
                assert !controller.checkAccess("owner");
                return;
            }
            assert name.getText().isEmpty() && !controller.checkAccess("login");
            assert controller.allows(Permission.EXPORT_DATA) == user.strip().equalsIgnoreCase("owner");
            if (expected == Screen.POS || expected == Screen.KITCHEN) assert !controller.checkAccess("reports");
            controller.logout();
            assert controller.currentScreen() == Screen.HOME && !controller.checkAccess(expected.name());
        });
    }

    private static void awaitCompletion() throws Exception {
        var ready = new AtomicBoolean();
        for (int i = 0; i < 500; i++) {
            SwingUtilities.invokeAndWait(() -> ready.set(submit.isEnabled()));
            if (ready.get()) return;
            Thread.sleep(20);
        }
        throw new AssertionError("Sign-in timed out");
    }
}
