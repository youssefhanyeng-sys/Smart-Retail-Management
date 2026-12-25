package ui.gui;

import expense_transaction_queries.FinancialReport;
import notification.Notification;
import notification.NotificationPriority;
import store.Accounts;
import store.LiveStore;
import store.StaffSession;

import java.awt.*;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

/**
 * The owner's and manager's start page: today's sales, the kitchen queue, the person's own
 * shift and every alert (low or expiring stock, ready orders), with links to act on them.
 */
final class OwnerDashboard extends BackOfficeScreen {
    private final LiveStore store;
    private final SessionSource session;
    private final ScreenController controller;
    private final JLabel greeting = new JLabel(" ");
    private final JLabel sales = value();
    private final JLabel average = value();
    private final JLabel queue = value();
    private final JLabel shift = value();
    final DefaultListModel<Notification> alerts = new DefaultListModel<>();
    private final JList<Notification> alertList = new JList<>(alerts);
    private final JLabel alertTitle = new JLabel("Alerts");

    OwnerDashboard(LiveStore store, SessionSource session, ScreenController controller) {
        this.store = store;
        this.session = session;
        this.controller = controller;
        greeting.setFont(greeting.getFont().deriveFont(Font.BOLD, 18f));
        greeting.setForeground(new Color(24, 55, 49));

        JPanel tiles = new JPanel(new GridLayout(1, 4, 12, 0));
        tiles.setOpaque(false);
        tiles.add(tile("Net sales today", sales, "Reports", "reports"));
        tiles.add(tile("Sales today", average, "Receipts", "returns"));
        tiles.add(tile("Kitchen queue", queue, "Kitchen", "kitchen"));
        tiles.add(tile("My shift", shift, "My shift", "my_shift"));

        JPanel north = new JPanel(new BorderLayout(0, 12));
        north.setOpaque(false);
        north.add(greeting, BorderLayout.NORTH);
        north.add(tiles, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        JPanel alertPanel = section(null);
        alertTitle.setFont(alertTitle.getFont().deriveFont(Font.BOLD, 15f));
        alertPanel.add(alertTitle, BorderLayout.NORTH);
        alertList.setCellRenderer((list, alert, index, selected, focus) -> {
            JLabel row = (JLabel) new DefaultListCellRenderer().getListCellRendererComponent(list,
                    (alert.getPriority() == NotificationPriority.HIGH ? "!  " : "    ") + alert.getMessage(),
                    index, selected, focus);
            row.setBorder(new EmptyBorder(6, 8, 6, 8));
            if (!selected && alert.getPriority() == NotificationPriority.HIGH) row.setForeground(ERROR);
            return row;
        });
        alertPanel.add(new JScrollPane(alertList), BorderLayout.CENTER);
        JPanel links = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        links.setOpaque(false);
        for (String[] link : new String[][]{{"Till", "pos"}, {"Stock", "inventory"}, {"Suppliers", "suppliers"},
                {"Staff shifts", "shifts"}}) {
            links.add(button(link[0], () -> controller.navigateTo(link[1])));
        }
        alertPanel.add(links, BorderLayout.SOUTH);
        add(alertPanel, BorderLayout.CENTER);
    }

    private static JLabel value() {
        JLabel value = new JLabel(" ");
        value.setFont(value.getFont().deriveFont(Font.BOLD, 19f));
        value.setForeground(new Color(24, 55, 49));
        return value;
    }

    private JPanel tile(String title, JLabel value, String linkText, String screen) {
        JPanel card = section(null);
        JLabel caption = new JLabel(title);
        caption.setForeground(new Color(90, 90, 90));
        card.add(caption, BorderLayout.NORTH);
        card.add(value, BorderLayout.CENTER);
        JButton open = button(linkText, () -> controller.navigateTo(screen));
        open.setName("today-" + screen);
        card.add(open, BorderLayout.SOUTH);
        return card;
    }

    @Override
    public void refresh() {
        StaffSession me = session.get();
        LocalDate today = LocalDate.now();
        int hour = LocalTime.now().getHour();
        greeting.setText((hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening") + ", "
                + me.getFullName().split(" ")[0] + "   |   "
                + today.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)));
        Accounts accounts = store.accounts();
        String currency = accounts.currency();
        FinancialReport report = accounts.report(me, today, today);
        sales.setText(Money.money(report.netSales()) + " " + currency);
        average.setText(report.getSalesCount() + (report.getSalesCount() == 0 ? "" : "  |  avg " + Money.money(report.averageSale())));
        long waiting = store.kitchenBoard(me).size();
        queue.setText(waiting == 0 ? "Empty" : waiting + (waiting == 1 ? " order" : " orders"));
        Accounts.ShiftView mine = accounts.currentShift(me);
        shift.setText(mine == null ? "Not open" : "Drawer " + Money.money(mine.getExpectedCash()));
        List<Notification> current = store.alerts(me);
        alerts.clear();
        List<Notification> sorted = new ArrayList<>(current);
        sorted.sort(new Comparator<Notification>() {
            @Override
            public int compare(Notification first, Notification second) {
                return second.getPriority().compareTo(first.getPriority());
            }
        });
        for (Notification notification : sorted) {
            alerts.addElement(notification);
        }
        alertTitle.setText(current.isEmpty() ? "No alerts. Stock and orders look fine."
                : current.size() + (current.size() == 1 ? " alert" : " alerts"));
    }

    String salesText() { return sales.getText(); }
    String shiftText() { return shift.getText(); }
}
