package ui.gui;

import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import javax.swing.*;

/**
 * Smooth animated startup splash screen for Smart Coffee GUI mode.
 * Plays a crisp ~1.8s intro (rising steam, sliding brand title, gold progress sweep)
 * before revealing {@link MainFrame}. Click anywhere to skip immediately.
 */
public final class SplashIntro {
    private static final int WIDTH = 560;
    private static final int HEIGHT = 320;
    private static final int DURATION_MS = 1850;
    private static final int FRAME_MS = 16;

    private SplashIntro() { }

    /** Plays the intro off-blocking on the EDT, then runs {@code onFinished}. */
    public static void play(Runnable onFinished) {
        if (GraphicsEnvironment.isHeadless()) {
            onFinished.run();
            return;
        }
        JWindow window = new JWindow();
        window.setSize(WIDTH, HEIGHT);
        window.setLocationRelativeTo(null);
        window.setBackground(new Color(0, 0, 0, 0));

        IntroCanvas canvas = new IntroCanvas();
        window.setContentPane(canvas);

        final long startTime = System.nanoTime();
        final boolean[] done = {false};
        final Timer timer = new Timer(FRAME_MS, null);

        Runnable finish = () -> {
            if (done[0]) return;
            done[0] = true;
            timer.stop();
            window.dispose();
            onFinished.run();
        };

        canvas.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                finish.run();
            }
        });

        timer.addActionListener(e -> {
            float elapsedMs = (System.nanoTime() - startTime) / 1_000_000f;
            float t = Math.min(1f, elapsedMs / DURATION_MS);
            canvas.setProgress(t);
            // Smooth fade-out during the final 16% of the intro
            if (t > 0.84f) {
                float fade = 1f - ((t - 0.84f) / 0.16f);
                setWindowOpacity(window, Math.max(0f, fade));
            } else if (t < 0.12f) {
                setWindowOpacity(window, Math.min(1f, t / 0.12f));
            } else {
                setWindowOpacity(window, 1f);
            }
            if (t >= 1f) {
                finish.run();
            }
        });

        setWindowOpacity(window, 0.05f);
        window.setVisible(true);
        timer.start();
    }

    private static void setWindowOpacity(JWindow window, float opacity) {
        try {
            window.setOpacity(Math.max(0f, Math.min(1f, opacity)));
        } catch (UnsupportedOperationException ignored) {
            // Systems without per-window opacity still play the full canvas animation.
        } catch (IllegalComponentStateException ignored) {
            // Systems without per-window opacity still play the full canvas animation.
        }
    }

    private static float easeOutCubic(float x) {
        float t = Math.max(0f, Math.min(1f, x));
        return 1f - (float) Math.pow(1f - t, 3);
    }

    private static final class IntroCanvas extends JPanel {
        private final BufferedImage hero = Images.coffeeHero();
        private float progress = 0f;

        IntroCanvas() {
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        }

        void setProgress(float progress) {
            this.progress = progress;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            int w = getWidth();
            int h = getHeight();
            Shape clip = new RoundRectangle2D.Double(1, 1, w - 2, h - 2, 24, 24);
            g2.setClip(clip);

            // Base espresso-forest background
            g2.setColor(Theme.INK);
            g2.fillRect(0, 0, w, h);

            // Subtle Ken Burns zoom on hero coffee photo
            if (hero != null) {
                float zoom = 1.0f + progress * 0.05f;
                double scale = Math.max((double) w / hero.getWidth(), (double) h / hero.getHeight()) * zoom;
                int dw = (int) Math.ceil(hero.getWidth() * scale);
                int dh = (int) Math.ceil(hero.getHeight() * scale);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.42f));
                g2.drawImage(hero, (w - dw) / 2, (h - dh) / 2, dw, dh, null);
                g2.setComposite(AlphaComposite.SrcOver);
            }

            // Deep editorial radial/linear vignette
            GradientPaint overlay = new GradientPaint(
                    0, 0, new Color(16, 40, 35, 225),
                    0, h, new Color(14, 34, 30, 245)
            );
            g2.setPaint(overlay);
            g2.fillRect(0, 0, w, h);

            // Animated gold emblem badge + coffee cup icon
            float emblemT = easeOutCubic(progress / 0.35f);
            int cx = w / 2;
            int cy = 104 + Math.round((1f - emblemT) * 14f);
            int badgeSize = 68;
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, emblemT));
            g2.setColor(new Color(212, 163, 89, 38));
            g2.fillRoundRect(cx - badgeSize / 2, cy - badgeSize / 2, badgeSize, badgeSize, 18, 18);
            g2.setColor(Theme.GOLD);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(cx - badgeSize / 2, cy - badgeSize / 2, badgeSize, badgeSize, 18, 18);

            // Coffee cup silhouette
            g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(new RoundRectangle2D.Double(cx - 15, cy - 6, 24, 18, 5, 5));
            g2.draw(new Arc2D.Double(cx + 6, cy - 3, 10, 10, -90, 180, Arc2D.OPEN));
            g2.draw(new Line2D.Double(cx - 18, cy + 16, cx + 16, cy + 16));

            // Animated gently rising steam wisps
            float steamPhase = progress * 5.2f;
            for (int i = -1; i <= 1; i++) {
                float sx = cx - 3 + i * 7;
                float shift = (steamPhase + i * 0.7f) % 1.8f;
                float steamAlpha = (float) Math.sin(Math.min(1f, shift / 1.8f) * Math.PI) * emblemT;
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0f, steamAlpha * 0.85f)));
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D steam = new Path2D.Double();
                double baseY = cy - 11 - shift * 6;
                steam.moveTo(sx, baseY);
                steam.curveTo(sx - 3, baseY - 4, sx + 3, baseY - 8, sx, baseY - 12);
                g2.draw(steam);
            }

            // Sliding "Smart Coffee" headline
            float titleT = easeOutCubic((progress - 0.14f) / 0.36f);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, titleT));
            g2.setFont(Theme.font(Font.BOLD, 34f));
            String title = "Smart Coffee";
            FontMetrics fm = g2.getFontMetrics();
            int titleY = 190 + Math.round((1f - titleT) * 16f);
            g2.setColor(Color.WHITE);
            g2.drawString(title, cx - fm.stringWidth(title) / 2, titleY);

            // Fading subtitle
            float subT = easeOutCubic((progress - 0.28f) / 0.34f);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, subT));
            g2.setFont(Theme.font(Font.PLAIN, 13.5f));
            String subtitle = "ARTISAN POS  ·  KITCHEN  ·  MANAGEMENT";
            FontMetrics sfm = g2.getFontMetrics();
            g2.setColor(new Color(204, 218, 213));
            g2.drawString(subtitle, cx - sfm.stringWidth(subtitle) / 2, 218);

            // Sleek bottom progress bar sweep
            g2.setComposite(AlphaComposite.SrcOver);
            int barW = 240;
            int barX = cx - barW / 2;
            int barY = 266;
            g2.setColor(new Color(255, 255, 255, 36));
            g2.fillRoundRect(barX, barY, barW, 4, 4, 4);
            int fillW = Math.round(barW * easeOutCubic(Math.min(1f, progress / 0.88f)));
            g2.setColor(Theme.GOLD);
            g2.fillRoundRect(barX, barY, fillW, 4, 4, 4);

            // Soft gold hairline outer border
            g2.setClip(null);
            g2.setColor(new Color(212, 163, 89, 110));
            g2.setStroke(new BasicStroke(1.2f));
            g2.draw(clip);

            g2.dispose();
        }
    }
}
