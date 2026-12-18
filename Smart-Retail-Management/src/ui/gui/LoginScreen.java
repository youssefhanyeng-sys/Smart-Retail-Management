package ui.gui;

import authentication_and_security.AuthenticationService;
import authentication_and_security.Password;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import java.awt.*;
import java.util.Objects;
import java.util.concurrent.ExecutionException;

/** Staff sign-in. The controller unlocks staff screens only after Swing accepts the result. */
public final class LoginScreen extends JPanel {
    /** Checks credentials off the Swing thread. Throws for a failed sign-in. */
    public interface Authenticator {
        /** Returns the role, such as CASHIER. */
        String login(String username, char[] password);
        void logout();
    }

    private final Authenticator auth;
    private final ScreenController controller;
    private final JTextField usernameField = new JTextField(22);
    private final JPasswordField passwordField = new JPasswordField(22);
    private final JButton submit = new JButton("Sign in");
    private final JLabel message = new JLabel(" ");
    private boolean busy;

    public LoginScreen(AuthenticationService auth, ScreenController controller) {
        this(new Authenticator() {
            public String login(String username, char[] password) { return auth.login(username, password).getRole(); }
            public void logout() { auth.logout(); }
        }, controller, null);
        Objects.requireNonNull(auth);
    }

    /** {@code extra} is shown under the form, for example a first-owner button. */
    public LoginScreen(Authenticator auth, ScreenController controller, JComponent extra) {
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
        message.putClientProperty("html.disable", true);
        if (extra != null) form.add(extra);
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
        new SwingWorker<String, Void>() {
            protected String doInBackground() {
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
                    String role = get();
                    clearFields();
                    Screen landing = switch (role) {
                        case "OWNER" -> Screen.OWNER;
                        case "MANAGER" -> Screen.REPORTS;
                        case "CASHIER" -> Screen.POS;
                        case "BARISTA" -> Screen.KITCHEN;
                        default -> Screen.HOME;
                    };
                    // A window without the role's own screen opens the first one the role can use.
                    Screen target = Screen.HOME;
                    for (Screen option : new Screen[]{landing, Screen.POS, Screen.KITCHEN, Screen.RETURNS}) {
                        if (controller.checkAccess(option.name())) {
                            target = option;
                            break;
                        }
                    }
                    controller.navigateTo(target.name());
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
