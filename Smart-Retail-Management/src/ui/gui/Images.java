package ui.gui;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.swing.*;

/** Loads bundled café photography and renders rounded cover-cropped image panels. */
final class Images {
    private static BufferedImage cachedHero;
    private static boolean heroLoaded;

    private Images() { }

    static BufferedImage coffeeHero() {
        if (heroLoaded) return cachedHero;
        heroLoaded = true;
        try {
            InputStream stream = Images.class.getResourceAsStream("/ui/gui/assets/coffee-hero.jpg");
            if (stream != null) {
                try {
                    cachedHero = ImageIO.read(stream);
                    return cachedHero;
                } finally {
                    stream.close();
                }
            }
        } catch (IOException ignored) { }

        for (Path candidate : new Path[]{
                Path.of("src/ui/gui/assets/coffee-hero.jpg"),
                Path.of("Smart-Retail-Management/src/ui/gui/assets/coffee-hero.jpg")
        }) {
            if (Files.exists(candidate)) {
                try {
                    cachedHero = ImageIO.read(candidate.toFile());
                    return cachedHero;
                } catch (IOException ignored) { }
            }
        }
        return null;
    }

    /** A rounded hero banner with a cover-cropped photo and a dark green gradient overlay for readable text. */
    static final class HeroPanel extends JPanel {
        private final BufferedImage image;
        private final int radius;

        HeroPanel(BufferedImage image, LayoutManager layout, int radius) {
            super(layout);
            this.image = image;
            this.radius = radius;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);

            int w = getWidth();
            int h = getHeight();
            Shape clip = new RoundRectangle2D.Double(0, 0, w - 1, h - 1, radius, radius);
            g2.setClip(clip);

            // Base rich forest green fallback
            g2.setColor(Theme.INK);
            g2.fillRect(0, 0, w, h);

            if (image != null) {
                double scale = Math.max((double) w / image.getWidth(), (double) h / image.getHeight());
                int dw = (int) Math.ceil(image.getWidth() * scale);
                int dh = (int) Math.ceil(image.getHeight() * scale);
                int dx = (w - dw) / 2;
                int dy = (h - dh) / 2;
                g2.drawImage(image, dx, dy, dw, dh, null);
            }

            // Smooth left-to-right forest green vignette for crisp white typography
            GradientPaint scrim = new GradientPaint(
                    0, 0, new Color(18, 44, 39, 232),
                    w * 0.72f, 0, new Color(18, 44, 39, 70)
            );
            g2.setPaint(scrim);
            g2.fillRect(0, 0, w, h);

            // Subtle bottom sheen
            GradientPaint bottom = new GradientPaint(
                    0, h * 0.65f, new Color(18, 44, 39, 0),
                    0, h, new Color(14, 34, 30, 120)
            );
            g2.setPaint(bottom);
            g2.fillRect(0, 0, w, h);

            g2.setClip(null);
            g2.setColor(new Color(24, 55, 49, 40));
            g2.draw(clip);
            g2.dispose();
            super.paintComponent(g);
        }
    }
}
