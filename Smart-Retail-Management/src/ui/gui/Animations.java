package ui.gui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.*;

/**
 * Lightweight Swing animations (hover color easing, pulsing live dots, and crisp screen reveals).
 * All timers are low-overhead and stop automatically when their component is hidden.
 */
final class Animations {
    private Animations() { }

    /** Linearly blends two colors by {@code t} in [0, 1]. */
    static Color blend(Color a, Color b, float t) {
        float clamped = Math.max(0f, Math.min(1f, t));
        int r = Math.round(a.getRed() + (b.getRed() - a.getRed()) * clamped);
        int g = Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * clamped);
        int bl = Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * clamped);
        int al = Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * clamped);
        return new Color(r, g, bl, al);
    }

    /** Smoothly eases a button's background between {@code rest} and {@code hover}. */
    static void installHoverFade(AbstractButton button, Color rest, Color hover) {
        final float[] progress = {0f};
        final int[] direction = {-1};
        Timer timer = new Timer(16, null);
        timer.addActionListener(e -> {
            progress[0] += direction[0] * 0.16f;
            if (progress[0] <= 0f) {
                progress[0] = 0f;
                timer.stop();
            } else if (progress[0] >= 1f) {
                progress[0] = 1f;
                timer.stop();
            }
            if (button.isEnabled()) {
                button.setBackground(blend(rest, hover, progress[0]));
            }
        });
        button.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                if (!button.isEnabled()) return;
                direction[0] = 1;
                if (!timer.isRunning()) timer.start();
            }
            @Override public void mouseExited(MouseEvent e) {
                direction[0] = -1;
                if (!timer.isRunning()) timer.start();
            }
        });
    }

    /** Smoothly transitions the background of a panel card on mouse hover. */
    static void installCardHover(JComponent card, Color rest, Color hover, Runnable onClick) {
        final float[] progress = {0f};
        final int[] direction = {-1};
        Timer timer = new Timer(16, null);
        timer.addActionListener(e -> {
            progress[0] += direction[0] * 0.15f;
            if (progress[0] <= 0f) {
                progress[0] = 0f;
                timer.stop();
            } else if (progress[0] >= 1f) {
                progress[0] = 1f;
                timer.stop();
            }
            card.setBackground(blend(rest, hover, progress[0]));
            card.repaint();
        });
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        card.addMouseListener(new MouseAdapter() {
            @Override public void mouseEntered(MouseEvent e) {
                direction[0] = 1;
                if (!timer.isRunning()) timer.start();
            }
            @Override public void mouseExited(MouseEvent e) {
                direction[0] = -1;
                if (!timer.isRunning()) timer.start();
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (onClick != null) onClick.run();
            }
        });
    }

    /** A tiny animated pulsing status dot (great for "Shift open" or "Live feed"). */
    static final class PulsingDot extends JComponent {
        private Color color;
        private float phase = 0f;
        private final Timer timer;

        PulsingDot(Color color) {
            this.color = color;
            setPreferredSize(new Dimension(16, 16));
            setMinimumSize(new Dimension(16, 16));
            setMaximumSize(new Dimension(16, 16));
            setOpaque(false);
            timer = new Timer(45, e -> {
                phase += 0.10f;
                if (phase > Math.PI * 2) phase -= (float) (Math.PI * 2);
                repaint();
            });
            addHierarchyListener(e -> {
                if ((e.getChangeFlags() & java.awt.event.HierarchyEvent.SHOWING_CHANGED) != 0) {
                    if (isShowing()) timer.start();
                    else timer.stop();
                }
            });
        }

        void setColor(Color color) {
            this.color = color;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float pulse = (float) (0.5 + 0.5 * Math.sin(phase));
            int cx = getWidth() / 2;
            int cy = getHeight() / 2;
            int haloR = Math.round(5 + pulse * 3);
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), Math.round(55 * (1f - pulse * 0.55f))));
            g2.fill(new Ellipse2D.Double(cx - haloR, cy - haloR, haloR * 2, haloR * 2));
            g2.setColor(color);
            g2.fill(new Ellipse2D.Double(cx - 4, cy - 4, 8, 8));
            g2.dispose();
        }
    }

    /** Wraps the card container with a subtle fade-in transition when switching screens. */
    static final class FadeLayer extends JPanel {
        private float alpha = 1f;
        private Timer timer;

        FadeLayer(LayoutManager layout) {
            super(layout);
            setOpaque(false);
        }

        void playFadeIn() {
            if (GraphicsEnvironment.isHeadless()) return;
            if (timer != null && timer.isRunning()) timer.stop();
            alpha = 0.25f;
            timer = new Timer(16, e -> {
                alpha += 0.14f;
                if (alpha >= 1f) {
                    alpha = 1f;
                    ((Timer) e.getSource()).stop();
                }
                repaint();
            });
            timer.start();
        }

        @Override
        public void paint(Graphics g) {
            if (alpha >= 0.99f) {
                super.paint(g);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            super.paint(g2);
            g2.dispose();
        }
    }
}
