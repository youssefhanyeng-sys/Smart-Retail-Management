package ui.gui;

import kitchen.KitchenService.PreparationTicket;
import kitchen.KitchenService;
import order.OrderStatus;
import ui.gui.ScreenController.Screen;

import java.awt.*;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.View;

/** Reads the same queue that checkout fills. No local copy of order status. */
public final class KitchenScreen extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color INK = Theme.INK;
    private static final Color BACKGROUND = new Color(236, 232, 223);
    /** The queue this board shows: the saved store's kitchen tickets. */
    public interface Board {
        List<PreparationTicket> preparationBoard();
        // A button from an older board must never advance the next stage.
        OrderStatus advance(int ticketId, OrderStatus displayedStatus);
    }

    private final Board shop;
    private final String mode;
    private final ScreenController controller;
    private final JLabel summary = new JLabel();
    private final Animations.PulsingDot liveDot = new Animations.PulsingDot(Theme.SUCCESS);
    private final Lane waiting = new Lane(OrderStatus.PAID, "Waiting", "Start preparation", Theme.WARNING);
    private final Lane preparing = new Lane(OrderStatus.PREPARING, "Preparing", "Mark ready", Theme.INFO);
    private final Lane ready = new Lane(OrderStatus.READY, "Ready", "Mark delivered", Theme.SUCCESS);
    private final List<Lane> lanes = List.of(waiting, preparing, ready);

    KitchenScreen(Board shop, String mode, ScreenController controller) {
        super(new BorderLayout(0, 14));
        this.shop = shop;
        this.mode = mode;
        this.controller = controller;
        setOpaque(false);
        JPanel tools = Theme.card(new BorderLayout(12, 0), 10, 16);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(liveDot);
        summary.setFont(Theme.font(Font.BOLD, 13.5f));
        summary.setForeground(INK);
        summary.putClientProperty("html.disable", true);
        left.add(summary);
        tools.add(left, BorderLayout.CENTER);
        JButton refresh = Theme.secondaryButton("Refresh queue");
        refresh.setIcon(Icons.of(Icons.Glyph.REFRESH, 15, INK));
        refresh.setIconTextGap(7);
        refresh.addActionListener(event -> controller.refreshCurrentScreen());
        tools.add(refresh, BorderLayout.EAST);
        add(tools, BorderLayout.NORTH);
        JPanel board = new JPanel(new GridLayout(1, 3, 14, 0));
        board.setOpaque(false);
        for (Lane lane : lanes) {
            board.add(lane);
        }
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
        } catch (SecurityException failure) {
            for (Lane lane : lanes) lane.display(List.of());
            summary.setText("Queue unavailable");
            controller.showError("Could not read the kitchen queue. Check access and refresh.");
        } catch (IllegalStateException failure) {
            for (Lane lane : lanes) lane.display(List.of());
            summary.setText("Queue unavailable");
            controller.showError("Could not read the kitchen queue. Check access and refresh.");
        }
    }

    private void advance(PreparationTicket ticket, JButton action) {
        if (!canUseBoard() || !action.isEnabled()) return;
        action.setEnabled(false);
        try {
            OrderStatus next = shop.advance(ticket.getTicketId(), ticket.getStatus());
            refresh();
            if (next == OrderStatus.COMPLETED)
                summary.setText("Order #" + ticket.getOrderNumber() + " delivered.    " + summary.getText());
        } catch (IllegalArgumentException failure) {
            refresh();
            controller.showError("Ticket changed or access denied. Check the refreshed queue.");
        } catch (IllegalStateException failure) {
            refresh();
            controller.showError("Ticket changed or access denied. Check the refreshed queue.");
        } catch (SecurityException failure) {
            refresh();
            controller.showError("Ticket changed or access denied. Check the refreshed queue.");
        }
    }

    private static String description(PreparationTicket ticket) {
        StringBuilder text = new StringBuilder(ticket.getPickupName());
        if (ticket.getTableNumber() > 0) text.append("   •   Table ").append(ticket.getTableNumber());
        for (KitchenService.PreparationLine line : ticket.getLines()) {
            text.append("\n\n").append(line.getQuantity().toPlainString()).append(" × ").append(line.getProduct());
            if (!line.getSize().isBlank()) text.append(" · ").append(line.getSize());
            for (String option : line.getOptions()) text.append("\n+ ").append(option);
            if (!line.getInstructions().isBlank()) text.append("\nNote: ").append(line.getInstructions());
        }
        if (!ticket.getNotes().isBlank()) text.append("\n\nOrder note: ").append(ticket.getNotes());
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

        private final Color accent;

        Lane(OrderStatus stage, String title, String command, Color color) {
            super(new BorderLayout());
            this.stage = stage;
            this.title = title;
            this.command = command;
            this.accent = color;
            setName(stage.name());
            setOpaque(false);
            heading.setOpaque(true);
            heading.setBackground(color);
            heading.setForeground(Color.WHITE);
            heading.setFont(Theme.font(Font.BOLD, 14.5f));
            heading.setBorder(new EmptyBorder(11, 14, 11, 14));
            add(heading, BorderLayout.NORTH);
            stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
            stack.setBackground(BACKGROUND);
            stack.setBorder(new EmptyBorder(10, 10, 10, 10));
            scroll.getViewport().setBackground(BACKGROUND);
            scroll.getVerticalScrollBar().setUnitIncrement(18);
            scroll.setBorder(BorderFactory.createMatteBorder(0, 1, 1, 1, Theme.BORDER));
            scroll.setPreferredSize(new Dimension(225, 348));
            add(scroll, BorderLayout.CENTER);
        }

        void display(List<PreparationTicket> tickets) {
            stack.removeAll();
            int count = 0;
            for (PreparationTicket ticket : tickets) {
                if (ticket.getStatus() != stage) continue;
                stack.add(card(ticket));
                stack.add(Box.createVerticalStrut(10));
                count++;
            }
            heading.setText(title + "  (" + count + ")");
            if (count == 0) {
                JLabel empty = new JLabel("No tickets in " + title.toLowerCase(java.util.Locale.ROOT));
                empty.setFont(Theme.font(Font.PLAIN, 12.5f));
                empty.setForeground(Theme.MUTED);
                empty.setBorder(new EmptyBorder(18, 6, 18, 6));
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
            panel.setName("ticket-" + ticket.getTicketId());
            panel.setBackground(Theme.SURFACE);
            panel.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 4, 0, 0, accent),
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(Theme.BORDER, 1),
                            new EmptyBorder(12, 12, 12, 12))));
            JLabel number = new JLabel("Order #" + ticket.getOrderNumber() + "   ·   " + TIME.format(ticket.getQueuedAt()));
            number.setForeground(INK);
            number.setFont(Theme.font(Font.BOLD, 14f));
            panel.add(number, BorderLayout.NORTH);
            JTextArea items = new JTextArea(description(ticket)) {
                @Override public Dimension getPreferredSize() {
                    int width = Math.max(140, scroll.getViewport().getWidth() - 46);
                    View view = getUI().getRootView(this);
                    view.setSize(width, Integer.MAX_VALUE);
                    return new Dimension(1, (int) Math.ceil(view.getPreferredSpan(javax.swing.text.View.Y_AXIS)));
                }
            };
            items.setEditable(false);
            items.setLineWrap(true);
            items.setWrapStyleWord(true);
            items.setBackground(Theme.SURFACE);
            items.setFont(Theme.font(Font.PLAIN, 13f));
            items.setForeground(Theme.TEXT);
            panel.add(items, BorderLayout.CENTER);
            JButton action = Theme.primaryButton(command);
            action.getAccessibleContext().setAccessibleName(command + " for order " + ticket.getOrderNumber());
            action.addActionListener(event -> advance(ticket, action));
            panel.add(action, BorderLayout.SOUTH);
            return panel;
        }
    }
}
