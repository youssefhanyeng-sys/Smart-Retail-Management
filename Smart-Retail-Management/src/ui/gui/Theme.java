package ui.gui;

import java.awt.*;
import java.util.Map;
import javax.swing.*;
import javax.swing.border.AbstractBorder;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.text.JTextComponent;

/**
 * Smart Coffee design system and look-and-feel installer.
 * FlatLaf (lib/flatlaf-3.8.jar) is loaded by name, so the console, tests and runs without the jar
 * keep working by falling back to the system look.
 */
public final class Theme {
    // Brand & neutral palette
    static final Color INK = new Color(24, 55, 49);
    static final Color INK_HOVER = new Color(34, 73, 65);
    static final Color INK_SOFT = new Color(230, 238, 234);
    static final Color GOLD = new Color(212, 163, 89);
    static final Color GOLD_SOFT = new Color(251, 243, 228);
    static final Color CANVAS = new Color(245, 242, 235);
    static final Color SURFACE = Color.WHITE;
    static final Color SURFACE_ALT = new Color(250, 248, 244);
    static final Color BORDER = new Color(227, 221, 208);
    static final Color BORDER_STRONG = new Color(204, 196, 179);
    static final Color TEXT = new Color(30, 43, 40);
    static final Color MUTED = new Color(102, 115, 110);

    // Semantic colors
    static final Color SUCCESS = new Color(27, 110, 74);
    static final Color SUCCESS_BG = new Color(226, 242, 233);
    static final Color WARNING = new Color(154, 91, 19);
    static final Color WARNING_BG = new Color(253, 241, 214);
    static final Color DANGER = new Color(166, 46, 37);
    static final Color DANGER_BG = new Color(253, 234, 232);
    static final Color INFO = new Color(36, 86, 122);
    static final Color INFO_BG = new Color(229, 240, 247);

    /** Hex form of {@link #INK} passed to FlatLaf. */
    static final String ACCENT = "#183731";

    private static final String FONT_FAMILY = resolveFontFamily();

    private Theme() { }

    private static String resolveFontFamily() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("win")) return "Segoe UI";
        if (os.contains("mac")) return "SF Pro Text";
        return Font.SANS_SERIF;
    }

    /** Call once, before the first window is built. Returns true when FlatLaf is in use. */
    public static boolean install() {
        try {
            Class<?> flat = Class.forName("com.formdev.flatlaf.FlatLaf");
            flat.getMethod("setGlobalExtraDefaults", Map.class).invoke(null, Map.of(
                    "@accentColor", ACCENT,
                    "@background", "#F5F2EB",
                    "@foreground", "#1E2B28",
                    "@componentBackground", "#FFFFFF",
                    "@selectionBackground", "#E6EEEA",
                    "@selectionForeground", "#183731"
            ));
            UIManager.setLookAndFeel("com.formdev.flatlaf.FlatLightLaf");
            UIManager.put("defaultFont", font(Font.PLAIN, 13.5f));
            UIManager.put("Button.arc", 10);
            UIManager.put("Component.arc", 10);
            UIManager.put("TextComponent.arc", 8);
            UIManager.put("ProgressBar.arc", 8);
            UIManager.put("CheckBox.icon.arc", 5);
            UIManager.put("Component.focusWidth", 1);
            UIManager.put("Component.innerFocusWidth", 0);
            UIManager.put("ScrollBar.showButtons", false);
            UIManager.put("ScrollBar.width", 10);
            UIManager.put("ScrollBar.thumbArc", 999);
            UIManager.put("ScrollBar.trackArc", 999);
            UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
            UIManager.put("Table.showHorizontalLines", true);
            UIManager.put("Table.showVerticalLines", false);
            UIManager.put("Table.gridColor", new Color(236, 232, 223));
            UIManager.put("Table.alternateRowColor", SURFACE_ALT);
            UIManager.put("Table.selectionBackground", INK_SOFT);
            UIManager.put("Table.selectionForeground", INK);
            UIManager.put("Table.rowHeight", 36);
            UIManager.put("Table.cellMargins", new Insets(6, 12, 6, 12));
            UIManager.put("TableHeader.background", SURFACE_ALT);
            UIManager.put("TableHeader.foreground", MUTED);
            UIManager.put("TableHeader.font", font(Font.BOLD, 12f));
            UIManager.put("TableHeader.separatorColor", BORDER);
            UIManager.put("TableHeader.bottomSeparatorColor", BORDER);
            UIManager.put("TableHeader.height", 36);
            UIManager.put("TabbedPane.showTabSeparators", false);
            UIManager.put("TabbedPane.tabHeight", 38);
            UIManager.put("TabbedPane.tabInsets", new Insets(0, 16, 0, 16));
            UIManager.put("TabbedPane.underlineColor", INK);
            UIManager.put("TabbedPane.hoverColor", new Color(238, 234, 225));
            UIManager.put("TabbedPane.contentSeparatorColor", BORDER);
            UIManager.put("TextField.margin", new Insets(6, 10, 6, 10));
            UIManager.put("PasswordField.margin", new Insets(6, 10, 6, 10));
            UIManager.put("ComboBox.padding", new Insets(5, 8, 5, 8));
            UIManager.put("Spinner.padding", new Insets(4, 8, 4, 8));
            UIManager.put("Panel.background", CANVAS);
            UIManager.put("OptionPane.background", SURFACE);
            UIManager.put("OptionPane.messageForeground", TEXT);
            return true;
        } catch (ReflectiveOperationException missing) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException ignored) {
                // Keep Swing's default look.
            } catch (UnsupportedLookAndFeelException ignored) {
                // Keep Swing's default look.
            }
            return false;
        } catch (LinkageError missing) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException ignored) {
                // Keep Swing's default look.
            } catch (UnsupportedLookAndFeelException ignored) {
                // Keep Swing's default look.
            }
            return false;
        } catch (UnsupportedLookAndFeelException missing) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (ReflectiveOperationException ignored) {
                // Keep Swing's default look.
            } catch (UnsupportedLookAndFeelException ignored) {
                // Keep Swing's default look.
            }
            return false;
        }
    }

    static Font font(int style, float size) {
        return new Font(FONT_FAMILY, style, Math.round(size)).deriveFont(size);
    }

    static JPanel card(LayoutManager layout, int padY, int padX) {
        JPanel panel = new RoundedPanel(layout, 14, SURFACE, BORDER);
        panel.setBorder(new EmptyBorder(padY, padX, padY, padX));
        return panel;
    }

    static JPanel tintedCard(LayoutManager layout, Color fill, Color borderColor, int radius, int padY, int padX) {
        JPanel panel = new RoundedPanel(layout, radius, fill, borderColor);
        panel.setBorder(new EmptyBorder(padY, padX, padY, padX));
        return panel;
    }

    static Border cardBorder(Color line, int radius, int padY, int padX) {
        return BorderFactory.createCompoundBorder(new RoundedLineBorder(line, radius, 1), new EmptyBorder(padY, padX, padY, padX));
    }

    static JLabel heading(String text, float size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.BOLD, size));
        label.setForeground(color);
        return label;
    }

    static JLabel muted(String text, float size) {
        JLabel label = new JLabel(text);
        label.setFont(font(Font.PLAIN, size));
        label.setForeground(MUTED);
        return label;
    }

    static JLabel pill(String text, Color fg, Color bg) {
        JLabel badge = new JLabel(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(getBackground());
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setOpaque(false);
        badge.setBackground(bg);
        badge.setForeground(fg);
        badge.setFont(font(Font.BOLD, 11.5f));
        badge.setBorder(new EmptyBorder(3, 10, 3, 10));
        return badge;
    }

    static JButton primaryButton(String text) {
        JButton button = new JButton(text);
        stylePrimaryButton(button);
        return button;
    }

    static void stylePrimaryButton(JButton button) {
        button.setBackground(INK);
        button.setForeground(Color.WHITE);
        button.setFont(font(Font.BOLD, 13.5f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(new EmptyBorder(9, 16, 9, 16));
        button.putClientProperty("JButton.buttonType", "roundRect");
    }

    static JButton secondaryButton(String text) {
        JButton button = new JButton(text);
        styleSecondaryButton(button);
        return button;
    }

    static void styleSecondaryButton(JButton button) {
        button.setBackground(SURFACE);
        button.setForeground(INK);
        button.setFont(font(Font.BOLD, 13f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(cardBorder(BORDER_STRONG, 10, 7, 14));
    }

    static void styleDangerButton(JButton button) {
        button.setBackground(DANGER_BG);
        button.setForeground(DANGER);
        button.setFont(font(Font.BOLD, 13f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setBorder(cardBorder(new Color(235, 190, 186), 10, 7, 14));
    }

    static void styleField(JTextComponent field) {
        field.setFont(font(Font.PLAIN, 13.5f));
        field.setForeground(TEXT);
        field.setBackground(SURFACE);
    }

    static void styleTable(JTable table) {
        table.setRowHeight(36);
        table.setFont(font(Font.PLAIN, 13f));
        table.setForeground(TEXT);
        table.setBackground(SURFACE);
        table.setSelectionBackground(INK_SOFT);
        table.setSelectionForeground(INK);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(new Color(236, 232, 223));
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.getTableHeader().setReorderingAllowed(false);

        JTableHeader header = table.getTableHeader();
        header.setBackground(SURFACE_ALT);
        header.setForeground(MUTED);
        header.setFont(font(Font.BOLD, 12f));
        header.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, BORDER));
        header.setPreferredSize(new Dimension(header.getPreferredSize().width, 38));

        TableCellRenderer defaultHeader = header.getDefaultRenderer();
        header.setDefaultRenderer((tbl, value, isSelected, hasFocus, row, col) -> {
            Component c = defaultHeader.getTableCellRendererComponent(tbl, value, isSelected, hasFocus, row, col);
            if (c instanceof JLabel) {
                JLabel lbl = (JLabel) c;
                lbl.setBorder(new EmptyBorder(0, 12, 0, 12));
                lbl.setBackground(SURFACE_ALT);
                lbl.setForeground(MUTED);
                lbl.setFont(font(Font.BOLD, 11.5f));
                lbl.setHorizontalAlignment(SwingConstants.LEFT);
            }
            return c;
        });

        table.setDefaultRenderer(Object.class, new ModernCellRenderer());
    }

    static JScrollPane styleScroll(JScrollPane scroll) {
        scroll.setBorder(BorderFactory.createLineBorder(BORDER, 1));
        scroll.getViewport().setBackground(SURFACE);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        return scroll;
    }

    static String escapeHtml(String value) {
        if (value == null) return "";
        return value.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static final class ModernCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean isSelected,
                                                       boolean hasFocus, int row, int column) {
            super.getTableCellRendererComponent(table, value, isSelected, false, row, column);
            setBorder(new EmptyBorder(0, 12, 0, 12));
            setFont(font(Font.PLAIN, 13f));
            if (isSelected) {
                setBackground(INK_SOFT);
                setForeground(INK);
            } else {
                setBackground(row % 2 == 0 ? SURFACE : SURFACE_ALT);
                setForeground(TEXT);
            }
            return this;
        }
    }

    static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color fill;
        private final Color stroke;

        RoundedPanel(LayoutManager layout, int radius, Color fill, Color stroke) {
            super(layout);
            this.radius = radius;
            this.fill = fill;
            this.stroke = stroke;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth();
            int h = getHeight();
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w - 1, h - 1, radius, radius);
            if (stroke != null) {
                g2.setColor(stroke);
                g2.drawRoundRect(0, 0, w - 1, h - 1, radius, radius);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    static final class RoundedLineBorder extends AbstractBorder {
        private final Color color;
        private final int radius;
        private final int thickness;

        RoundedLineBorder(Color color, int radius, int thickness) {
            this.color = color;
            this.radius = radius;
            this.thickness = thickness;
        }

        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(thickness));
            int off = thickness / 2;
            g2.drawRoundRect(x + off, y + off, width - thickness - 1, height - thickness - 1, radius, radius);
            g2.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(thickness, thickness, thickness, thickness);
        }
    }
}
