package ui.gui;

import java.awt.*;
import java.awt.geom.*;
import java.util.Locale;
import javax.swing.*;

/**
 * Crisp vector icons drawn with Java 2D so the desktop app stays sharp at any DPI
 * with zero external icon dependencies.
 */
final class Icons {
    enum Glyph {
        HOME,
        MENU,
        TABLES,
        LOCK,
        TILL,
        KITCHEN,
        REFUND,
        PRODUCTS,
        STOCK,
        STAFF,
        SETTINGS,
        LOGOUT,
        EXIT,
        SEARCH,
        PLUS,
        MINUS,
        TRASH,
        RECEIPT,
        CLOCK,
        USER,
        REFRESH,
        ARROW_RIGHT,
        SETUP,
        BRAND_CUP,
        CHECK
    }

    private Icons() { }

    static Icon of(Glyph glyph, int size, Color color) {
        return new VectorIcon(glyph, size, color);
    }

    /** Creates a rounded square miniature illustration tailored to a menu product name. */
    static Icon productBadge(String productName, boolean available) {
        String lower = productName == null ? "" : productName.toLowerCase(Locale.ROOT);
        Color bg;
        Color fg;
        Kind kind;
        if (lower.contains("iced") || lower.contains("cold") || lower.contains("frappe") || lower.contains("tonic")) {
            bg = new Color(224, 238, 245);
            fg = new Color(36, 94, 128);
            kind = Kind.ICED;
        } else if (lower.contains("matcha") || lower.contains("tea") || lower.contains("chai") || lower.contains("mint")) {
            bg = new Color(226, 241, 228);
            fg = new Color(41, 108, 65);
            kind = Kind.TEA;
        } else if (lower.contains("croissant") || lower.contains("pastry") || lower.contains("danish") || lower.contains("muffin") || lower.contains("cake")) {
            bg = new Color(252, 238, 214);
            fg = new Color(158, 94, 22);
            kind = Kind.PASTRY;
        } else if (lower.contains("cookie") || lower.contains("brownie") || lower.contains("biscuit")) {
            bg = new Color(246, 232, 220);
            fg = new Color(128, 74, 38);
            kind = Kind.COOKIE;
        } else if (lower.contains("water") || lower.contains("juice") || lower.contains("bottle") || lower.contains("soda")) {
            bg = new Color(230, 236, 248);
            fg = new Color(46, 78, 138);
            kind = Kind.BOTTLE;
        } else {
            bg = new Color(242, 234, 221);
            fg = new Color(84, 52, 28);
            kind = Kind.HOT_CUP;
        }
        if (!available) {
            bg = new Color(235, 233, 228);
            fg = new Color(145, 145, 140);
        }
        return new ProductThumb(kind, bg, fg, 44);
    }

    private enum Kind { HOT_CUP, ICED, TEA, PASTRY, COOKIE, BOTTLE }

    private static final class ProductThumb implements Icon {
        private final Kind kind;
        private final Color bg;
        private final Color fg;
        private final int size;

        ProductThumb(Kind kind, Color bg, Color fg, int size) {
            this.kind = kind;
            this.bg = bg;
            this.fg = fg;
            this.size = size;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);

            // Soft rounded background tile
            g2.setColor(bg);
            g2.fillRoundRect(0, 0, size, size, 12, 12);

            g2.setColor(fg);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double s = size;
            switch (kind) {
                case HOT_CUP:
                    g2.fillRoundRect((int) (s * 0.26), (int) (s * 0.36), (int) (s * 0.42), (int) (s * 0.34), 6, 6);
                    g2.draw(new Arc2D.Double(s * 0.62, s * 0.41, s * 0.16, s * 0.19, -90, 180, Arc2D.OPEN));
                    g2.draw(new Line2D.Double(s * 0.22, s * 0.74, s * 0.72, s * 0.74));
                    g2.draw(new Line2D.Double(s * 0.38, s * 0.24, s * 0.38, s * 0.30));
                    g2.draw(new Line2D.Double(s * 0.50, s * 0.20, s * 0.50, s * 0.29));
                    break;
                case ICED: {
                    Path2D cup = new Path2D.Double();
                    cup.moveTo(s * 0.30, s * 0.34);
                    cup.lineTo(s * 0.70, s * 0.34);
                    cup.lineTo(s * 0.63, s * 0.78);
                    cup.lineTo(s * 0.37, s * 0.78);
                    cup.closePath();
                    g2.draw(cup);
                    g2.draw(new Line2D.Double(s * 0.26, s * 0.34, s * 0.74, s * 0.34));
                    g2.draw(new Line2D.Double(s * 0.52, s * 0.18, s * 0.46, s * 0.50));
                    g2.fillRect((int) (s * 0.40), (int) (s * 0.47), (int) (s * 0.09), (int) (s * 0.09));
                    g2.fillRect((int) (s * 0.51), (int) (s * 0.54), (int) (s * 0.08), (int) (s * 0.08));
                    break;
                }
                case TEA: {
                    Path2D leaf = new Path2D.Double();
                    leaf.moveTo(s * 0.28, s * 0.72);
                    leaf.quadTo(s * 0.28, s * 0.26, s * 0.74, s * 0.26);
                    leaf.quadTo(s * 0.74, s * 0.72, s * 0.28, s * 0.72);
                    g2.fill(leaf);
                    g2.setColor(bg);
                    g2.draw(new Line2D.Double(s * 0.32, s * 0.68, s * 0.60, s * 0.40));
                    break;
                }
                case PASTRY:
                    g2.draw(new Arc2D.Double(s * 0.20, s * 0.32, s * 0.60, s * 0.44, 10, 160, Arc2D.OPEN));
                    g2.fill(new Ellipse2D.Double(s * 0.35, s * 0.37, s * 0.30, s * 0.28));
                    g2.draw(new Arc2D.Double(s * 0.22, s * 0.42, s * 0.22, s * 0.22, 100, 180, Arc2D.OPEN));
                    g2.draw(new Arc2D.Double(s * 0.56, s * 0.42, s * 0.22, s * 0.22, -100, 180, Arc2D.OPEN));
                    break;
                case COOKIE:
                    g2.fill(new Ellipse2D.Double(s * 0.24, s * 0.24, s * 0.52, s * 0.52));
                    g2.setColor(bg);
                    g2.fill(new Ellipse2D.Double(s * 0.37, s * 0.36, s * 0.08, s * 0.08));
                    g2.fill(new Ellipse2D.Double(s * 0.55, s * 0.42, s * 0.08, s * 0.08));
                    g2.fill(new Ellipse2D.Double(s * 0.43, s * 0.56, s * 0.08, s * 0.08));
                    break;
                case BOTTLE:
                    g2.drawRoundRect((int) (s * 0.38), (int) (s * 0.32), (int) (s * 0.24), (int) (s * 0.46), 6, 6);
                    g2.fillRect((int) (s * 0.43), (int) (s * 0.21), (int) (s * 0.14), (int) (s * 0.10));
                    g2.draw(new Line2D.Double(s * 0.38, s * 0.52, s * 0.62, s * 0.52));
                    break;
            }
            g2.dispose();
        }
    }

    private static final class VectorIcon implements Icon {
        private final Glyph glyph;
        private final int size;
        private final Color color;

        VectorIcon(Glyph glyph, int size, Color color) {
            this.glyph = glyph;
            this.size = size;
            this.color = color;
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g2.translate(x, y);
            double s = size / 24.0;
            g2.scale(s, s);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));

            switch (glyph) {
                case HOME: {
                    Path2D roof = new Path2D.Double();
                    roof.moveTo(3, 11);
                    roof.lineTo(12, 3.5);
                    roof.lineTo(21, 11);
                    g2.draw(roof);
                    g2.draw(new Rectangle2D.Double(5.5, 10.5, 13, 10));
                    g2.draw(new Rectangle2D.Double(10, 14.5, 4, 6));
                    break;
                }
                case MENU:
                case BRAND_CUP:
                    g2.draw(new RoundRectangle2D.Double(4, 8, 12, 9, 3, 3));
                    g2.draw(new Arc2D.Double(14.5, 9.5, 5, 5, -90, 180, Arc2D.OPEN));
                    g2.draw(new Line2D.Double(3, 20, 18, 20));
                    g2.draw(new Line2D.Double(7.5, 4, 7.5, 6));
                    g2.draw(new Line2D.Double(11.5, 3, 11.5, 6));
                    break;
                case TABLES:
                    g2.draw(new RoundRectangle2D.Double(3.5, 3.5, 7, 7, 2, 2));
                    g2.draw(new RoundRectangle2D.Double(13.5, 3.5, 7, 7, 2, 2));
                    g2.draw(new RoundRectangle2D.Double(3.5, 13.5, 7, 7, 2, 2));
                    g2.draw(new RoundRectangle2D.Double(13.5, 13.5, 7, 7, 2, 2));
                    break;
                case LOCK:
                    g2.draw(new RoundRectangle2D.Double(5, 11, 14, 10, 3, 3));
                    g2.draw(new Arc2D.Double(8, 4.5, 8, 10, 0, 180, Arc2D.OPEN));
                    g2.fill(new Ellipse2D.Double(10.8, 14.8, 2.4, 2.4));
                    break;
                case TILL:
                    g2.draw(new RoundRectangle2D.Double(3, 6, 18, 13, 3, 3));
                    g2.draw(new Line2D.Double(3, 10.5, 21, 10.5));
                    g2.draw(new Line2D.Double(7, 15, 10, 15));
                    g2.draw(new Line2D.Double(14.5, 15, 17, 15));
                    break;
                case KITCHEN: {
                    Path2D flame = new Path2D.Double();
                    flame.moveTo(12, 3.5);
                    flame.curveTo(17, 8, 19, 11.5, 18, 15.5);
                    flame.curveTo(17.2, 18.8, 14.8, 20.5, 12, 20.5);
                    flame.curveTo(9.2, 20.5, 6.8, 18.8, 6, 15.5);
                    flame.curveTo(5, 12, 7.5, 8.8, 10, 7);
                    flame.curveTo(10, 9.5, 11, 10, 12, 3.5);
                    g2.draw(flame);
                    break;
                }
                case REFUND: {
                    g2.draw(new Arc2D.Double(5, 6, 14, 14, -20, 215, Arc2D.OPEN));
                    Path2D head = new Path2D.Double();
                    head.moveTo(5, 5.5);
                    head.lineTo(5, 10.5);
                    head.lineTo(10, 10.5);
                    g2.draw(head);
                    break;
                }
                case PRODUCTS:
                    g2.draw(new Path2D.Double() {{
                        moveTo(12, 3.5); lineTo(20.5, 8); lineTo(12, 12.5); lineTo(3.5, 8); closePath();
                    }});
                    g2.draw(new Path2D.Double() {{
                        moveTo(3.5, 12.5); lineTo(12, 17); lineTo(20.5, 12.5);
                    }});
                    g2.draw(new Path2D.Double() {{
                        moveTo(3.5, 16.5); lineTo(12, 21); lineTo(20.5, 16.5);
                    }});
                    break;
                case STOCK:
                    g2.draw(new Path2D.Double() {{
                        moveTo(12, 3.5); lineTo(20, 7.5); lineTo(20, 16.5); lineTo(12, 20.5); lineTo(4, 16.5); lineTo(4, 7.5); closePath();
                    }});
                    g2.draw(new Line2D.Double(4, 7.5, 12, 11.5));
                    g2.draw(new Line2D.Double(20, 7.5, 12, 11.5));
                    g2.draw(new Line2D.Double(12, 11.5, 12, 20.5));
                    break;
                case STAFF:
                case USER:
                    g2.draw(new Ellipse2D.Double(8, 4.5, 8, 8));
                    g2.draw(new Arc2D.Double(4, 14, 16, 12, 0, 180, Arc2D.OPEN));
                    break;
                case SETTINGS:
                    g2.draw(new Ellipse2D.Double(9, 9, 6, 6));
                    g2.draw(new Ellipse2D.Double(5, 5, 14, 14));
                    g2.draw(new Line2D.Double(12, 2.5, 12, 5));
                    g2.draw(new Line2D.Double(12, 19, 12, 21.5));
                    g2.draw(new Line2D.Double(2.5, 12, 5, 12));
                    g2.draw(new Line2D.Double(19, 12, 21.5, 12));
                    break;
                case LOGOUT:
                    g2.draw(new Path2D.Double() {{
                        moveTo(10, 4); lineTo(5, 4); lineTo(5, 20); lineTo(10, 20);
                    }});
                    g2.draw(new Line2D.Double(9.5, 12, 20, 12));
                    g2.draw(new Path2D.Double() {{
                        moveTo(15.5, 7.5); lineTo(20, 12); lineTo(15.5, 16.5);
                    }});
                    break;
                case EXIT:
                    g2.draw(new Arc2D.Double(4.5, 5.5, 15, 15, 130, 280, Arc2D.OPEN));
                    g2.draw(new Line2D.Double(12, 3, 12, 11.5));
                    break;
                case SEARCH:
                    g2.draw(new Ellipse2D.Double(4.5, 4.5, 11.5, 11.5));
                    g2.draw(new Line2D.Double(14.5, 14.5, 20, 20));
                    break;
                case PLUS:
                    g2.draw(new Line2D.Double(12, 5, 12, 19));
                    g2.draw(new Line2D.Double(5, 12, 19, 12));
                    break;
                case MINUS:
                    g2.draw(new Line2D.Double(5, 12, 19, 12));
                    break;
                case TRASH:
                    g2.draw(new Line2D.Double(4, 7, 20, 7));
                    g2.draw(new Line2D.Double(9, 4, 15, 4));
                    g2.draw(new Path2D.Double() {{
                        moveTo(6.5, 7); lineTo(7.5, 20); lineTo(16.5, 20); lineTo(17.5, 7);
                    }});
                    g2.draw(new Line2D.Double(10.5, 11, 10.5, 16.5));
                    g2.draw(new Line2D.Double(13.5, 11, 13.5, 16.5));
                    break;
                case RECEIPT:
                    g2.draw(new Path2D.Double() {{
                        moveTo(5.5, 3.5); lineTo(18.5, 3.5); lineTo(18.5, 20.5);
                        lineTo(15.5, 18.5); lineTo(12, 20.5); lineTo(8.5, 18.5); lineTo(5.5, 20.5); closePath();
                    }});
                    g2.draw(new Line2D.Double(8.5, 8.5, 15.5, 8.5));
                    g2.draw(new Line2D.Double(8.5, 12.5, 15.5, 12.5));
                    break;
                case CLOCK:
                    g2.draw(new Ellipse2D.Double(3.5, 3.5, 17, 17));
                    g2.draw(new Line2D.Double(12, 7.5, 12, 12));
                    g2.draw(new Line2D.Double(12, 12, 15.5, 14));
                    break;
                case REFRESH:
                    g2.draw(new Arc2D.Double(4.5, 4.5, 15, 15, 35, 290, Arc2D.OPEN));
                    g2.draw(new Path2D.Double() {{
                        moveTo(19, 4.5); lineTo(19, 9.5); lineTo(14, 9.5);
                    }});
                    break;
                case ARROW_RIGHT:
                    g2.draw(new Line2D.Double(4.5, 12, 19.5, 12));
                    g2.draw(new Path2D.Double() {{
                        moveTo(13.5, 6); lineTo(19.5, 12); lineTo(13.5, 18);
                    }});
                    break;
                case SETUP:
                    g2.draw(new Line2D.Double(4, 7, 20, 7));
                    g2.draw(new Line2D.Double(4, 17, 20, 17));
                    g2.fill(new Ellipse2D.Double(7, 4.5, 5, 5));
                    g2.fill(new Ellipse2D.Double(12, 14.5, 5, 5));
                    break;
                case CHECK:
                    g2.draw(new Path2D.Double() {{
                    moveTo(4.5, 12.5); lineTo(9.5, 17.5); lineTo(19.5, 6.5);
                }});
                    break;
            }
            g2.dispose();
        }
    }
}
