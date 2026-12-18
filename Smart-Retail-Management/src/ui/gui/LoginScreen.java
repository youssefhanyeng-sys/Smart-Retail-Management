package ui.gui;

import authentication_and_security.AuthenticationService;
import authentication_and_security.Employee;
import authentication_and_security.Password;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import java.awt.*;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

/** Staff sign-in for a controller backed by the same authentication service. */
public final class LoginScreen extends JPanel {
    private final AuthenticationService auth;
    private final ScreenController controller;
    private final JTextField usernameField = new JTextField(22);
    private final JPasswordField passwordField = new JPasswordField(22);
    private final JButton submit = new JButton("Sign in");
    private final JLabel message = new JLabel(" ");
    private boolean busy;

    public LoginScreen(AuthenticationService auth, ScreenController controller) {
        super(new GridBagLayout());
        this.auth = Objects.requireNonNull(auth);
        this.controller = Objects.requireNonNull(controller);
        setOpaque(false);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 6));
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        addField(form, "Username", usernameField);
        addField(form, "Password", passwordField);
        form.add(submit);
        form.add(message);
        add(form);
        submit.addActionListener(e -> submitLogin());
        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(e -> submitLogin());
    }

    private static void addField(JPanel form, String title, JTextField field) {
        JLabel label = new JLabel(title);
        label.setLabelFor(field);
        form.add(label);
        form.add(field);
    }

    public void submitLogin() {
        if (busy || controller.currentScreen() != Screen.LOGIN || !controller.checkAccess("login")) return;
        String name = usernameField.getText().strip();
        char[] secret = passwordField.getPassword();
        passwordField.setText("");
        if (name.isEmpty() || secret.length == 0) {
            Password.clear(secret);
            showLoginError();
            return;
        }
        long visit = controller.beginLogin();
        setBusy(true);
        message.setText("Signing in...");
        new SwingWorker<Employee, Void>() {
            protected Employee doInBackground() {
                try {
                    return auth.login(name, secret);
                } finally {
                    Password.clear(secret);
                }
            }

            protected void done() {
                setBusy(false);
                if (!controller.finishLogin(visit)) {
                    clearFields();
                    return;
                }
                try {
                    Employee employee = get();
                    clearFields();
                    Screen landing = switch (employee.getRole()) {
                        case "OWNER" -> Screen.OWNER;
                        case "MANAGER" -> Screen.REPORTS;
                        case "CASHIER" -> Screen.POS;
                        case "BARISTA" -> Screen.KITCHEN;
                        default -> Screen.HOME;
                    };
                    controller.navigateTo(controller.checkAccess(landing.name()) ? landing.name() : "home");
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    auth.logout();
                    showLoginError();
                } catch (ExecutionException ex) {
                    showLoginError();
                }
            }
        }.execute();
    }

    private void setBusy(boolean value) {
        busy = value;
        submit.setEnabled(!busy);
        usernameField.setEnabled(!busy);
        passwordField.setEnabled(!busy);
    }

    public void clearFields() {
        usernameField.setText("");
        passwordField.setText("");
        message.setText(" ");
    }

    public void showLoginError() {
        message.setText("Sign-in failed. Please try again.");
        passwordField.requestFocusInWindow();
    }
}
