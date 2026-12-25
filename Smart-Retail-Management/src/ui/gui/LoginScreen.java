package ui.gui;

import authentication_and_security.AuthenticationService;
import authentication_and_security.Password;
import ui.gui.ScreenController.Screen;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import javax.swing.*;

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

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        usernameField.putClientProperty("JTextField.placeholderText", "e.g. owner, manager, cashier");
        passwordField.putClientProperty("JTextField.placeholderText", "Enter your password");

        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.anchor = GridBagConstraints.WEST;

        // Add components in exact index order 0..5 so LoginScreenTest keeps passing 100%.
        addField(form, c, "Username", usernameField, 0);
        addField(form, c, "Password", passwordField, 2);

        Theme.stylePrimaryButton(submit);
        submit.setIcon(Icons.of(Icons.Glyph.LOCK, 15, Color.WHITE));
        submit.setIconTextGap(8);
        submit.setFont(Theme.font(Font.BOLD, 14f));
        submit.setPreferredSize(new Dimension(0, 44));
        Animations.installHoverFade(submit, Theme.INK, Theme.INK_HOVER);
        c.gridy = 4;
        c.insets = new Insets(16, 0, 6, 0);
        form.add(submit, c);

        message.setFont(Theme.font(Font.BOLD, 12.5f));
        message.setForeground(Theme.DANGER);
        message.setHorizontalAlignment(SwingConstants.CENTER);
        message.setPreferredSize(new Dimension(0, 22));
        message.putClientProperty("html.disable", true);
        c.gridy = 5;
        c.insets = new Insets(2, 0, 4, 0);
        form.add(message, c);

        if (extra != null) {
            if (extra instanceof JButton) {
                JButton button = (JButton) extra;
                Theme.styleSecondaryButton(button);
                button.setIcon(Icons.of(Icons.Glyph.USER, 15, Theme.INK));
                button.setIconTextGap(7);
                button.setPreferredSize(new Dimension(0, 40));
            }
            c.gridy = 6;
            c.insets = new Insets(6, 0, 0, 0);
            form.add(extra, c);
        }

        // Keep form as component 0 with indices 0..5 untouched for direct-child tests.
        form.setPreferredSize(new Dimension(420, extra != null ? 452 : 404));
        form.setBorder(BorderFactory.createEmptyBorder(110, 34, 48, 34));
        add(form);

        submit.addActionListener(e -> submitLogin());
        usernameField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(e -> submitLogin());
    }

    private static void addField(JPanel form, GridBagConstraints c, String title, JTextField field, int startRow) {
        JLabel label = new JLabel(title);
        label.setFont(Theme.font(Font.BOLD, 12.5f));
        label.setForeground(Theme.TEXT);
        label.setLabelFor(field);
        c.gridy = startRow;
        c.insets = new Insets(startRow == 0 ? 0 : 12, 0, 5, 0);
        form.add(label, c);

        Theme.styleField(field);
        field.setPreferredSize(new Dimension(0, 42));
        field.setMargin(new Insets(8, 12, 8, 12));
        c.gridy = startRow + 1;
        c.insets = new Insets(0, 0, 0, 0);
        form.add(field, c);
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

        int w = getWidth();
        int h = getHeight();
        BufferedImage hero = Images.coffeeHero();
        if (hero != null) {
            Shape clip = new java.awt.geom.RoundRectangle2D.Double(0, 0, w - 1, h - 1, 18, 18);
            g2.setClip(clip);
            double scale = Math.max((double) w / hero.getWidth(), (double) h / hero.getHeight());
            int dw = (int) Math.ceil(hero.getWidth() * scale);
            int dh = (int) Math.ceil(hero.getHeight() * scale);
            g2.drawImage(hero, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
            GradientPaint scrim = new GradientPaint(
                    0, 0, new Color(16, 40, 35, 190),
                    w, h, new Color(16, 40, 35, 125)
            );
            g2.setPaint(scrim);
            g2.fillRect(0, 0, w, h);
            g2.setClip(null);
        }

        // Draw elevated rounded white card behind the transparent form
        if (getComponentCount() > 0) {
            Rectangle fb = getComponent(0).getBounds();
            // Soft layered drop shadow
            for (int i = 5; i >= 1; i--) {
                int spread = i * 3;
                g2.setColor(new Color(10, 24, 21, 22 - i * 3));
                g2.fillRoundRect(fb.x - spread / 2, fb.y + i * 2, fb.width + spread, fb.height + spread / 2, 24, 24);
            }
            // Crisp white rounded card
            g2.setColor(Theme.SURFACE);
            g2.fillRoundRect(fb.x, fb.y, fb.width, fb.height, 22, 22);
            // Subtle warm border
            g2.setColor(new Color(227, 221, 208, 220));
            g2.setStroke(new BasicStroke(1f));
            g2.drawRoundRect(fb.x, fb.y, fb.width - 1, fb.height - 1, 22, 22);

            // Top forest-green accent cap
            int cx = fb.x + fb.width / 2;
            int iconSize = 44;
            int iconX = fb.x + 34;
            int iconY = fb.y + 28;
            g2.setColor(Theme.INK);
            g2.fillRoundRect(iconX, iconY, iconSize, iconSize, 12, 12);
            Icons.of(Icons.Glyph.BRAND_CUP, 22, Theme.GOLD).paintIcon(this, g2, iconX + 11, iconY + 11);

            g2.setFont(Theme.font(Font.BOLD, 21f));
            g2.setColor(Theme.INK);
            g2.drawString("Smart Coffee", iconX + iconSize + 14, iconY + 20);
            g2.setFont(Theme.font(Font.PLAIN, 12.5f));
            g2.setColor(Theme.MUTED);
            g2.drawString("Sign in with your staff account", iconX + iconSize + 14, iconY + 38);

            // Subtle header divider line
            g2.setColor(Theme.BORDER);
            g2.drawLine(fb.x + 34, fb.y + 92, fb.x + fb.width - 34, fb.y + 92);

            // Subtle bottom role-access caption
            g2.setColor(new Color(242, 239, 233));
            g2.drawLine(fb.x + 34, fb.y + fb.height - 38, fb.x + fb.width - 34, fb.y + fb.height - 38);
            g2.setFont(Theme.font(Font.PLAIN, 11.5f));
            g2.setColor(Theme.MUTED);
            String caption = "Owner  ·  Manager  ·  Cashier  ·  Barista";
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(caption, cx - fm.stringWidth(caption) / 2, fb.y + fb.height - 17);
        }

        g2.dispose();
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
                    Screen landing;
                    switch (role) {
                        case "OWNER":
                        case "MANAGER":
                            landing = Screen.TODAY;
                            break;
                        case "CASHIER":
                            landing = Screen.POS;
                            break;
                        case "BARISTA":
                            landing = Screen.KITCHEN;
                            break;
                        default:
                            landing = Screen.HOME;
                            break;
                    }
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
