package ui.gui;

import java.awt.GridLayout;
import java.io.IOException;
import java.util.Arrays;

import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.UIManager;

import authentication_and_security.Password;
import authentication_and_security.StaffPasswordRecovery;

public final class StaffRecoveryDialog {
    private StaffRecoveryDialog() {}

    public static void show(StaffPasswordRecovery recovery) {
        Object[] actions = {"Save recovery code", "Forgot password"};
        int action = JOptionPane.showOptionDialog(null, "Choose a staff account action.",
                "Staff password recovery", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE,
                UIManager.getIcon("OptionPane.questionIcon"), actions, actions[1]);
        if (action < 0) return;

        JTextField username = new JTextField(22);
        JPasswordField proof = new JPasswordField(22);
        JPasswordField replacement = new JPasswordField(22);
        JPasswordField confirmation = new JPasswordField(22);
        JPanel form = new JPanel(new GridLayout(0, 1, 0, 5));
        form.add(new JLabel("Staff username"));
        form.add(username);
        form.add(new JLabel(action == 0 ? "Current password" : "Saved recovery code"));
        form.add(proof);
        if (action == 1) {
            form.add(new JLabel("New password"));
            form.add(replacement);
            form.add(new JLabel("Confirm new password"));
            form.add(confirmation);
        }

        int result = JOptionPane.showConfirmDialog(null, form, actions[action].toString(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        char[] supplied = proof.getPassword();
        char[] password = replacement.getPassword();
        char[] repeated = confirmation.getPassword();
        proof.setText("");
        replacement.setText("");
        confirmation.setText("");
        try {
            if (result != JOptionPane.OK_OPTION) return;
            if (action == 0) {
                String code = recovery.issueCode(username.getText(), supplied);
                JTextField display = new JTextField(code);
                display.setEditable(false);
                JOptionPane.showMessageDialog(null, new Object[]{"Save this one-time code privately.", display},
                        "Recovery code", JOptionPane.INFORMATION_MESSAGE);
            } else {
                if (!Arrays.equals(password, repeated)) {
                    throw new IllegalArgumentException("The passwords do not match.");
                }
                recovery.reset(username.getText(), new String(supplied).strip(), password);
                JOptionPane.showMessageDialog(null, "Password saved. Use it the next time you sign in.");
            }
        } catch (IOException e) {
            JOptionPane.showMessageDialog(null, "Could not save account changes to the store.");
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(null, e.getMessage());
        } finally {
            Password.clear(supplied);
            Password.clear(password);
            Password.clear(repeated);
        }
    }
}
