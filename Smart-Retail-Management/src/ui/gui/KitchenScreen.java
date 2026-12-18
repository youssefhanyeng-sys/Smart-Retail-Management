package ui.gui;

import kitchen.KitchenService.PreparationTicket;
import order.OrderStatus;
import ui.console.DemoShop;
import ui.gui.ScreenController.Screen;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Reads the same queue that checkout fills. No local copy of order status. */
public final class KitchenScreen extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color INK = new Color(24, 55, 49);
    private static final Color BACKGROUND = new Color(235, 233, 224);
    /** The queue this board shows: the training shop or the saved store. */
    public interface Board {
        List<PreparationTicket> preparationBoard();
        // A button from an older board must never advance the next stage.
        OrderStatus advance(int ticketId, OrderStatus displayedStatus);
    }

    private final Board shop;
    private final String mode;
    private final ScreenController controller;
    private final JLabel summary = new JLabel();
    private final Lane waiting = new Lane(OrderStatus.PAID, "Waiting", "Start preparation", new Color(138, 81, 20));
    private final Lane preparing = new Lane(OrderStatus.PREPARING, "Preparing", "Mark ready", new Color(37, 86, 122));
    private final Lane ready = new Lane(OrderStatus.READY, "Ready", "Mark delivered", new Color(25, 105, 76));
    private final List<Lane> lanes = List.of(waiting, preparing, ready);

    KitchenScreen(DemoShop shop, ScreenController controller) {
        this(new Board() {
            public List<PreparationTicket> preparationBoard() { return shop.preparationBoard(); }
            public OrderStatus advance(int ticketId, OrderStatus shown) { return shop.advance(ticketId, shown); }
        }, "Training", controller);
    }

    KitchenScreen(Board shop, String mode, ScreenController controller) {
        super(new BorderLayout(0, 14));
        this.shop = shop;
        this.mode = mode;
        this.controller = controller;
        setOpaque(false);
        JPanel tools = new JPanel(new BorderLayout());
        tools.setOpaque(false);
        summary.setForeground(INK);
        summary.putClientProperty("html.disable", true);
        tools.add(summary, BorderLayout.CENTER);
        JButton refresh = new JButton("Refresh queue");
        refresh.addActionListener(event -> controller.refreshCurrentScreen());
        tools.add(refresh, BorderLayout.EAST);
        add(tools, BorderLayout.NORTH);
        JPanel board = new JPanel(new GridLayout(1, 3, 12, 0));
        board.setOpaque(false);
        lanes.forEach(board::add);
        add(board, BorderLayout.CENTER);
    }

    private boolean canUseBoard() {
        if (controller.currentScreen() != Screen.KITCHEN) return false;
        if (controller.checkAccess("kitchen")) return true;
        controller.refreshCurrentScreen();
        return false;
    }

    public void refresh() {
        if (!canUseBoard()) return;
        try {
            List<PreparationTicket> tickets = shop.preparationBoard();
            for (Lane lane : lanes) lane.display(tickets);
            summary.setText(tickets.isEmpty() ? "No open tickets. Paid drinks will appear here."
                    : mode + "   •   " + tickets.size() + (tickets.size() == 1 ? " open ticket" : " open tickets"));
        } catch (SecurityException | IllegalStateException failure) {
            for (Lane lane : lanes) lane.display(List.of());
            summary.setText("Queue unavailable");
            controller.showError("Could not read the kitchen queue. Check access and refresh.");
        }
    }

    private void advance(PreparationTicket ticket, JButton action) {
        if (!canUseBoard() || !action.isEnabled()) return;
        action.setEnabled(false);
        try {
            OrderStatus next = shop.advance(ticket.ticketId(), ticket.status());
            refresh();
            if (next == OrderStatus.COMPLETED)
                summary.setText("Order #" + ticket.orderNumber() + " delivered.    " + summary.getText());
        } catch (IllegalArgumentException | IllegalStateException | SecurityException failure) {
            refresh();
            controller.showError("Ticket changed or access denied. Check the refreshed queue.");
        }
    }

    private static String description(PreparationTicket ticket) {
        StringBuilder text = new StringBuilder(ticket.pickupName());
        if (ticket.tableNumber() > 0) text.append("   •   Table ").append(ticket.tableNumber());
        for (var line : ticket.lines()) {
            text.append("\n\n").append(line.quantity().toPlainString()).append(" × ").append(line.product());
            if (!line.size().isBlank()) text.append(" · ").append(line.size());
            for (String option : line.options()) text.append("\n+ ").append(option);
            if (!line.instructions().isBlank()) text.append("\nNote: ").append(line.instructions());
        }
        if (!ticket.notes().isBlank()) text.append("\n\nOrder note: ").append(ticket.notes());
        return text.toString();
    }

    private final class Lane extends JPanel {
        private final OrderStatus stage;
        private final String title;
        private final String command;
        private final JLabel heading = new JLabel();
        private final JPanel stack = new JPanel();
        private final JScrollPane scroll = new JScrollPane(stack,
                JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);

        Lane(OrderStatus stage, String title, String command, Color color) {
            super(new BorderLayout());
            this.stage = stage;
            this.title = title;
            this.command = command;
            setName(stage.name());
            heading.setOpaque(true);
            heading.setBackground(color);
            heading.setForeground(Color.WHITE);
            heading.setFont(heading.getFont().deriveFont(Font.BOLD, 16f));
            heading.setBorder(new EmptyBorder(12, 12, 12, 12));
            add(heading, BorderLayout.NORTH);
            stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
            stack.setBackground(BACKGROUND);
            stack.setBorder(new EmptyBorder(8, 8, 0, 8));
            scroll.getViewport().setBackground(BACKGROUND);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            scroll.setBorder(null);
            scroll.setPreferredSize(new Dimension(225, 348));
            add(scroll, BorderLayout.CENTER);
        }

        void display(List<PreparationTicket> tickets) {
            stack.removeAll();
            int count = 0;
            for (var ticket : tickets) {
                if (ticket.status() != stage) continue;
                stack.add(card(ticket));
                stack.add(Box.createVerticalStrut(8));
                count++;
            }
            heading.setText(title + "   " + count);
            if (count == 0) {
                JLabel empty = new JLabel("No tickets");
                empty.setForeground(new Color(83, 94, 87));
                empty.setBorder(new EmptyBorder(14, 8, 14, 8));
                stack.add(empty);
            }
            stack.revalidate();
            stack.repaint();
        }

        private JPanel card(PreparationTicket ticket) {
            JPanel panel = new JPanel(new BorderLayout(0, 10)) {
                @Override public Dimension getMaximumSize() {
                    return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
                }
            };
            panel.setName("ticket-" + ticket.ticketId());
            panel.setBackground(Color.WHITE);
            panel.setBorder(new EmptyBorder(12, 12, 12, 12));
            JLabel number = new JLabel("Order #" + ticket.orderNumber() + "    ·    " + TIME.format(ticket.queuedAt()));
            number.setForeground(INK);
            number.setFont(number.getFont().deriveFont(Font.BOLD, 15f));
            panel.add(number, BorderLayout.NORTH);
            JTextArea items = new JTextArea(description(ticket)) {
                @Override public Dimension getPreferredSize() {
                    int width = Math.max(140, scroll.getViewport().getWidth() - 40);
                    var view = getUI().getRootView(this);
                    view.setSize(width, Integer.MAX_VALUE);
                    return new Dimension(1, (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS)));
                }
            };
            items.setEditable(false);
            items.setLineWrap(true);
            items.setWrapStyleWord(true);
            items.setFont(number.getFont().deriveFont(Font.PLAIN, 14f));
            items.setForeground(INK);
            panel.add(items, BorderLayout.CENTER);
            JButton action = new JButton(command);
            action.setBackground(INK);
            action.setForeground(Color.WHITE);
            action.setBorder(new EmptyBorder(9, 4, 9, 4));
            action.getAccessibleContext().setAccessibleName(command + " for order " + ticket.orderNumber());
            action.addActionListener(event -> advance(ticket, action));
            panel.add(action, BorderLayout.SOUTH);
            return panel;
        }
    }
}
