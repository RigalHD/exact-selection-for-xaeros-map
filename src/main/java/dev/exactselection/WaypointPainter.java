package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

/**
 * Waypoint marks in a picture, placed and colored as Xaero's WaypointRenderer draws them on the World Map: a shadow,
 * the pin in the waypoint's color and its letters in the game's font, or the skull of a death point. The sprites are
 * read from the two mods' own textures; a pin without its sprite is a plain plate.
 */
record WaypointPainter(WaypointAccess.Marks marks, BufferedImage pins, BufferedImage icons) {
    /** The pin's sprites in gui.png: one letter, two letters, and a temporary point's both a step to the right. */
    private static final int NARROW = 35, WIDE = 70, TEMPORARY = 83, TOP = 34;
    /** Pixels of the pin's sprite; the point it marks is at the middle of its lowest row but one. */
    private static final int HEIGHT = 43, NARROW_WIDTH = 30, WIDE_WIDTH = 43;
    /** A font pixel of the letters and of the skull, in sprite pixels. */
    private static final int LETTER = 3;

    /** A texture from the packs, top first, or null when it cannot be read. */
    static BufferedImage read(PixelFont.Resources resources, String id) {
        try {
            var packs = resources.stack(id);
            if (packs.isEmpty()) return null;
            try (InputStream in = packs.get(0).open()) {
                return ImageIO.read(in);
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not read {}; waypoints are drawn plain", id, e);
            return null;
        }
    }

    /** Onto a picture whose corner is at {@code originX, originZ}; {@code unit} is as for the names. */
    void paint(Graphics2D graphics, long originX, long originZ, int scale, int unit, float brightness, PixelFont font) {
        double size = marks.size() * unit;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            // All shadows lie under all pins.
            if (marks.backgrounds() && pins != null)
                for (WaypointAccess.Mark mark : marks.list()) {
                    float dark = (float) Math.min(1, brightness * fade(mark) / marks.setting());
                    at(g, mark, originX, originZ, scale, size)
                            .drawImage(
                                    tinted(pins, 0, 117, 41, 22, 0, dark),
                                    AffineTransform.getTranslateInstance(-14, -22),
                                    null);
                }
            for (WaypointAccess.Mark mark : marks.list()) {
                Graphics2D own = at(g, mark, originX, originZ, scale, size);
                if (marks.backgrounds()) pin(own, mark);
                if (mark.death()) skull(own);
                else letters(own, mark, font);
            }
        } finally {
            g.dispose();
        }
    }

    private static float fade(WaypointAccess.Mark mark) {
        return mark.disabled() ? 0.3f : 1;
    }

    private static Graphics2D at(
            Graphics2D g, WaypointAccess.Mark mark, long originX, long originZ, int scale, double size) {
        Graphics2D own = (Graphics2D) g.create();
        own.translate((mark.x() - originX) * scale, (mark.z() - originZ) * scale);
        own.scale(size, size);
        return own;
    }

    private void pin(Graphics2D g, WaypointAccess.Mark mark) {
        boolean wide = mark.symbol().length() > 1;
        int width = wide ? WIDE_WIDTH : NARROW_WIDTH;
        AffineTransform to = AffineTransform.getTranslateInstance(-width / 2.0, 1 - HEIGHT);
        if (pins == null) {
            g.setColor(new Color((int) (fade(mark) * 255) << 24 | mark.color() & 0xFFFFFF, true));
            g.translate(to.getTranslateX(), to.getTranslateY());
            g.fillRect(0, 0, width, HEIGHT);
            g.translate(-to.getTranslateX(), -to.getTranslateY());
            return;
        }
        int u = (wide ? WIDE : NARROW) + (mark.temporary() ? TEMPORARY : 0);
        g.drawImage(tinted(pins, u, TOP, width, HEIGHT, mark.color(), fade(mark)), to, null);
    }

    private void letters(Graphics2D g, WaypointAccess.Mark mark, PixelFont font) {
        String symbol = mark.symbol();
        // Without a background the letters stand around the point itself.
        int top = marks.backgrounds() ? -38 : -11;
        int white = (int) (fade(mark) * 255) << 24 | 0xFFFFFF;
        if (font != null && font.supports(symbol)) {
            g.translate(-LETTER * font.width(symbol) / 2.0, top);
            font.draw(g, symbol, 0, 0, LETTER, white);
        } else {
            g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 8 * LETTER));
            g.setColor(new Color(white, true));
            g.drawString(symbol, -g.getFontMetrics().stringWidth(symbol) / 2, top + 7 * LETTER);
        }
    }

    private void skull(Graphics2D g) {
        if (icons == null) return;
        g.translate(-9 * LETTER / 2.0, marks.backgrounds() ? -40 : -13);
        g.scale(LETTER, LETTER);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(tinted(icons, 0, 78, 9, 9, 0x3E3E3E, 1), 1, 1, null);
        g.drawImage(tinted(icons, 0, 78, 9, 9, 0xFCFCFC, 1), 0, 0, null);
    }

    /** A sprite multiplied by a color and an opacity, as the game tints it. */
    private static BufferedImage tinted(
            BufferedImage sheet, int u, int v, int width, int height, int rgb, float alpha) {
        BufferedImage sprite = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++)
            for (int x = 0; x < width; x++) {
                int pixel = sheet.getRGB(u + x, v + y);
                int out = Math.round((pixel >>> 24) * alpha) << 24;
                for (int shift = 0; shift <= 16; shift += 8)
                    out |= (pixel >> shift & 255) * (rgb >> shift & 255) / 255 << shift;
                sprite.setRGB(x, y, out);
            }
        return sprite;
    }
}
