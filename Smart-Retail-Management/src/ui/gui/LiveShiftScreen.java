package ui.gui;

import store.Accounts;
import store.LiveStore;
import store.StaffSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The signed-in person's cash shift: open it with the float in the drawer, watch the cash
 * the drawer should hold, and close it with the counted cash to see any difference.
 * Opening and closing both ask for the person's own password.
 */
final class LiveShiftScreen extends JPanel {
    private static final Color GREEN = new Color(24, 55, 49);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE dd MMM, HH:mm", Locale.ENGLISH);
    private final LiveStore store;
    private final Supplier<StaffSession> session;
    private final ScreenController controller;
    private final JLabel state = new JLabel(" ");
    private final JLabel opened = new JLabel(" ");
    private final JLabel openingCash = new JLabel(" ");
    private final JLabel expectedCash = new JLabel(" ");
    private final JLabel lastResult = new JLabel(" ");
    final JTextField cash = new JTextField(10);
    final JPasswordField password = new JPasswordField(12);
    final JLabel cashLabel = new JLabel("Cash in the drawer");
    final JButton action = new JButton("Open shift");
    final JLabel status = new JLabel(" ");
    private Accounts.ShiftView shift;

    LiveShiftScreen(LiveStore store, Supplier<StaffSession> session, ScreenController controller) {
        super(new BorderLayout(16, 0));
        this.store = store;
        this.session = session;
        this.controller = controller;
        setOpaque(false);

        JPanel summary = new JPanel(new GridLayout(0, 1, 0, 14));
        summary.setOpaque(false);
        state.setFont(state.getFont().deriveFont(Font.BOLD, 20f));
        state.setForeground(GREEN);
        summary.add(state);
        summary.add(opened);
        summary.add(openingCash);
        expectedCash.setFont(expectedCash.getFont().deriveFont(Font.BOLD, 16f));
        summary.add(expectedCash);
        summary.add(lastResult);
        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(Color.WHITE);
        card.setBorder(new EmptyBorder(24, 24, 24, 24));
        card.add(summary, BorderLayout.NORTH);
        add(card, BorderLayout.CENTER);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(new EmptyBorder(20, 20, 20, 20));
        GridBagConstraints at = new GridBagConstraints();
        at.gridx = 0;
        at.fill = GridBagConstraints.HORIZONTAL;
        at.insets = new Insets(0, 0, 8, 0);
        at.weightx = 1;
        form.add(cashLabel, at);
        cash.getAccessibleContext().setAccessibleName("Cash amount");
        form.add(cash, at);
        form.add(new JLabel("Your password"), at);
        password.getAccessibleContext().setAccessibleName("Your password");
        form.add(password, at);
        action.setBackground(GREEN);
        action.setForeground(Color.WHITE);
        action.addActionListener(e -> runAction(this::submit));
        password.addActionListener(e -> action.doClick());
        form.add(action, at);
        status.putClientProperty("html.disable", true);
        form.add(status, at);
        at.weighty = 1;
        form.add(Box.createGlue(), at);
        form.setPreferredSize(new Dimension(300, 300));
        add(form, BorderLayout.EAST);
    }

    void refresh() {
        if (!allowed()) return;
        password.setText("");
        try {
            shift = store.accounts().currentShift(session.get());
        } catch (RuntimeException failure) {
            shift = null;
            controller.showError(LivePOSScreen.message(failure));
        }
        String currency = store.accounts().currency();
        if (shift == null) {
            state.setText("Your shift is not open");
            opened.setText("Open it with the cash in the drawer before you sell.");
            openingCash.setText(" ");
            expectedCash.setText(" ");
            cashLabel.setText("Cash in the drawer now");
            action.setText("Open shift");
            if (cash.getText().isBlank()) cash.setText("0.00");
        } else {
            state.setText("Shift open");
            Duration length = Duration.between(shift.opened(), LocalDateTime.now());
            opened.setText("Since " + WHEN.format(shift.opened()) + "   (" + length.toHours() + " h "
                    + length.toMinutesPart() + " min)");
            openingCash.setText("Opening float   " + Money.money(shift.openingCash()) + " " + currency);
            expectedCash.setText("The drawer should hold   " + Money.money(shift.expectedCash()) + " " + currency);
            cashLabel.setText("Cash counted in the drawer");
            action.setText("Close shift");
            cash.setText("");
        }
    }

    private void submit() {
        char[] secret = password.getPassword();
        try {
            if (secret.length == 0) throw new IllegalArgumentException("Enter your password.");
            BigDecimal amount = Money.parse(cash.getText());
            if (shift == null) open(secret, amount);
            else close(secret, amount);
        } finally {
            java.util.Arrays.fill(secret, '\0');
            password.setText("");
        }
    }

    /** Opens the shift. Exposed for tests. */
    void open(char[] secret, BigDecimal float_) {
        try {
            store.accounts().openShift(session.get(), secret, float_);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        lastResult.setText(" ");
        status.setText("Shift opened.");
        refresh();
    }

    /** Closes the shift and shows the difference between counted and expected cash. Exposed for tests. */
    Accounts.ShiftView close(char[] secret, BigDecimal counted) {
        Accounts.ShiftView closed;
        try {
            closed = store.accounts().closeShift(session.get(), secret, counted);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        String currency = store.accounts().currency();
        int sign = closed.difference().signum();
        lastResult.setText("Last shift: expected " + Money.money(closed.expectedCash()) + ", counted "
                + Money.money(closed.countedCash()) + " " + currency + "   |   "
                + (sign == 0 ? "the drawer balances"
                : (sign > 0 ? "over by " : "short by ") + Money.money(closed.difference().abs()) + " " + currency));
        status.setText("Shift closed.");
        refresh();
        return closed;
    }

    String stateText() { return state.getText(); }
    String expectedText() { return expectedCash.getText(); }
    String resultText() { return lastResult.getText(); }

    private boolean allowed() {
        return controller.currentScreen() == ScreenController.Screen.MY_SHIFT && controller.checkAccess("my_shift");
    }

    private void runAction(Runnable work) {
        if (!allowed()) return;
        try {
            work.run();
        } catch (RuntimeException failure) {
            status.setText(LivePOSScreen.message(failure));
        }
    }
}
