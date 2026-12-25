package ui.gui;

import store.Accounts.DaySales;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import javax.swing.*;

/** A bar per day of net sales, with a light grid and the busiest day's amount on top. */
final class SalesChart extends JComponent {
    private static final Color BAR = new Color(24, 55, 49);
    private static final Color TODAY = new Color(214, 164, 88);
    private static final Color GRID = new Color(228, 224, 214);
    private static final Color TEXT = new Color(90, 90, 90);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private List<DaySales> days = List.of();
    private String currency = "";

    SalesChart() {
        setPreferredSize(new Dimension(520, 260));
    }

    void show(List<DaySales> data, String currency) {
        days = List.copyOf(data);
        this.currency = currency;
        BigDecimal total = BigDecimal.ZERO;
        for (DaySales daySales : days) {
            total = total.add(daySales.getNetSales());
        }
        setToolTipText(days.size() + " days, " + Money.money(total) + " " + currency + " net sales");
        repaint();
    }

    List<DaySales> days() { return days; }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int left = 64, right = 16, top = 24, bottom = 34;
        int width = getWidth() - left - right, height = getHeight() - top - bottom;
        g.setFont(getFont().deriveFont(11f));
        FontMetrics metrics = g.getFontMetrics();
        if (days.isEmpty() || width <= 0 || height <= 0) {
            g.setColor(TEXT);
            g.drawString("No sales in these dates.", left, top + 20);
            g.dispose();
            return;
        }
        BigDecimal max = days.get(0).getNetSales();
        for (DaySales day : days) {
            if (day.getNetSales().compareTo(max) > 0) {
                max = day.getNetSales();
            }
        }
        double scale = niceCeiling(Math.max(1, max.doubleValue()));
        for (int step = 0; step <= 4; step++) {
            int y = top + height - (int) Math.round(height * step / 4.0);
            g.setColor(GRID);
            g.drawLine(left, y, left + width, y);
            g.setColor(TEXT);
            String label = String.format(Locale.ENGLISH, "%,.0f", scale * step / 4);
            g.drawString(label, left - 8 - metrics.stringWidth(label), y + metrics.getAscent() / 2 - 1);
        }
        g.drawString(currency, 8, top - 8);
        double slot = width / (double) days.size();
        double barWidth = Math.max(2, Math.min(36, slot * 0.68));
        int labelEvery = Math.max(1, (int) Math.ceil(metrics.stringWidth("30 Sep") * 1.4 / slot));
        int busiest = 0;
        for (int i = 1; i < days.size(); i++)
            if (days.get(i).getNetSales().compareTo(days.get(busiest).getNetSales()) > 0) busiest = i;
        for (int i = 0; i < days.size(); i++) {
            DaySales day = days.get(i);
            double x = left + slot * i + (slot - barWidth) / 2;
            double barHeight = height * day.getNetSales().max(BigDecimal.ZERO).doubleValue() / scale;
            g.setColor(i == days.size() - 1 && day.getDay().equals(java.time.LocalDate.now()) ? TODAY : BAR);
            if (barHeight > 0) g.fill(new RoundRectangle2D.Double(x, top + height - barHeight, barWidth, barHeight, 4, 4));
            g.setColor(TEXT);
            boolean last = i == days.size() - 1;
            if (last || (i % labelEvery == 0 && days.size() - 1 - i >= labelEvery)) {
                String label = DAY.format(day.getDay());
                int lx = (int) (x + barWidth / 2 - metrics.stringWidth(label) / 2.0);
                g.drawString(label, Math.max(left - 10, lx), top + height + metrics.getAscent() + 6);
            }
            if (i == busiest && day.getNetSales().signum() > 0) {
                String amount = day.getNetSales().setScale(0, RoundingMode.HALF_UP).toPlainString();
                g.drawString(amount, (int) (x + barWidth / 2 - metrics.stringWidth(amount) / 2.0),
                        (int) (top + height - barHeight) - 5);
            }
        }
        g.dispose();
    }

    /** Rounds the axis top up to 1, 2 or 5 times a power of ten. */
    private static double niceCeiling(double value) {
        double power = Math.pow(10, Math.floor(Math.log10(value)));
        for (double step : new double[]{1, 2, 5, 10}) if (step * power >= value) return step * power;
        return 10 * power;
    }
}
