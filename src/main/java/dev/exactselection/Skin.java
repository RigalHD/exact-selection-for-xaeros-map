package dev.exactselection;

import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * The dark inventory look: its colors, as ARGB, and the pieces windows, buttons and overlays are made of. Gold means
 * chosen, green means do it, red means remove.
 */
final class Skin {
    static final int TEXT = 0xFFECEAE4, TITLE = 0xFFFFFFFF, MUTED = 0xFFB3B0AA, PLACEHOLDER = 0xFF98958F;
    static final int GOLD = 0xFFF4C95D, GREEN = 0xFF7BE07B, RED = 0xFFFF8D86, AQUA = 0xFF8FE9FF;
    /** A chosen row: its background, its text and its secondary text. */
    static final int CHOSEN = 0xFF4A3B17, CHOSEN_TEXT = 0xFFFFF1C4, CHOSEN_MUTED = 0xFFF1DDA6;
    /** The label of a value in a tooltip. */
    static final int TIP_LABEL = 0xFFB9B4C4;

    private static final int INK = 0xFF0B0B0D;
    private static final int WELL = 0xFF19191D, WELL_DARK = 0xFF0A0A0C, WELL_LIGHT = 0xFF484851;
    private static final int TIP_BACKGROUND = 0xF212061A, TIP_BORDER = 0xFF5A2DBE;
    private static final Identifier WINDOW = sprite("window");

    /** The side of a slot in a window and of a slot in the hotbar. */
    static final int SLOT = 18, HOTBAR_SLOT = 20;

    static final int FIELD_HEIGHT = 18;

    /** What a button is for; it decides the button's colors. */
    enum Kind {
        NORMAL(0xFF4B4B55, 0xFF6D6D79, 0xFF2A2A31, 0xFFF4F2EC),
        PRIMARY(0xFF2F7D3A, 0xFF62BD62, 0xFF154A20, 0xFFFFFFFF),
        DANGER(0xFF8C2B27, 0xFFC65C54, 0xFF4B1311, 0xFFFFFFFF),
        /** A switch or a tab that is on. */
        ON(0xFF5A4718, GOLD, GOLD, CHOSEN_TEXT),
        /** A button that cannot be pressed now. */
        OFF(0xFF2F2F36, 0xFF3B3B43, 0xFF222227, 0xFF8F8C87);
        final int fill, light, dark, text;

        Kind(int fill, int light, int dark, int text) {
            this.fill = fill;
            this.light = light;
            this.dark = dark;
            this.text = text;
        }
    }

    private Skin() {}

    static Identifier sprite(String path) {
        return Identifier.fromNamespaceAndPath("xaero_exact_selection", path);
    }

    /** {@code color} with every channel multiplied by {@code factor}; the alpha stays. */
    static int shade(int color, double factor) {
        int shaded = color & 0xFF000000;
        for (int shift = 0; shift <= 16; shift += 8)
            shaded |= (int) Math.min(255, Math.round((color >> shift & 0xFF) * factor)) << shift;
        return shaded;
    }

    static void window(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, WINDOW, x, y, width, height);
    }

    /** A sunken place for an icon or a picture; the chosen one has a gold ring. */
    static void slot(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean chosen) {
        g.fill(x, y, x + width, y + height, chosen ? CHOSEN : WELL);
        if (chosen) g.outline(x, y, width, height, GOLD);
        else bevel(g, x, y, width, height, WELL_DARK, WELL_LIGHT);
    }

    /** A raised row of a list. */
    static void row(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean chosen, boolean hovered) {
        double light = hovered ? 1.18 : 1;
        g.fill(x, y, x + width, y + height, shade(chosen ? CHOSEN : 0xFF36363D, light));
        if (chosen) g.outline(x, y, width, height, GOLD);
        else bevel(g, x, y, width, height, shade(0xFF44444C, light), shade(0xFF222227, light));
    }

    /** How a tab over a window looks. */
    enum Tab {
        /** Of what the window shows: it joins the window's body. */
        CURRENT,
        OTHER,
        /** What a dragged row would go to. */
        DROP
    }

    static void tab(GuiGraphicsExtractor g, Tab tab, int x, int y, int width, int height) {
        int fill = tab == Tab.CURRENT ? 0xFF2B2B31 : tab == Tab.DROP ? 0xFF24382A : 0xFF1E1E23;
        int light = tab == Tab.CURRENT ? 0xFF55555F : tab == Tab.DROP ? 0xFF3E6B46 : 0xFF33333A;
        g.fill(x, y, x + width, y + height, tab == Tab.DROP ? GREEN : 0xFF08080A);
        g.fill(x + 1, y + 1, x + width - 1, y + height, fill);
        g.fill(x + 1, y + 1, x + width - 2, y + 3, light);
        g.fill(x + 1, y + 1, x + 3, y + height, light);
        g.fill(x + width - 3, y + 3, x + width - 1, y + height, tab == Tab.CURRENT ? 0xFF15151A : 0xFF17171B);
    }

    static void button(GuiGraphicsExtractor g, Kind kind, int x, int y, int width, int height, boolean hovered) {
        double light = hovered && kind != Kind.OFF ? 1.18 : 1;
        g.fill(x, y, x + width, y + height, kind == Kind.ON ? GOLD : INK);
        g.fill(x + 1, y + 1, x + width - 1, y + height - 1, shade(kind.fill, light));
        if (kind != Kind.ON)
            bevel(g, x + 1, y + 1, width - 2, height - 2, shade(kind.light, light), shade(kind.dark, light));
    }

    static void field(GuiGraphicsExtractor g, int x, int y, int width, int height, boolean focused) {
        g.fill(x, y, x + width, y + height, 0xFF0D0D10);
        g.outline(x, y, width, height, focused ? GOLD : 0xFF5E5E69);
    }

    /** A slider's track, its filled part in {@code color} and its knob at {@code value} from 0 to 1. */
    static void slider(
            GuiGraphicsExtractor g, int x, int y, int width, int height, double value, int color, boolean hovered) {
        slot(g, x, y + 1, width, height - 2, false);
        int knob = x + (int) Math.round(value * (width - 8));
        g.fill(x + 2, y + 3, Math.max(x + 2, knob + 1), y + height - 3, 0xFF000000 | color);
        raised(g, knob, y, 8, height, hovered ? 0xFFE6E4DE : 0xFFC9C7C1, 0xFFFFFFFF, 0xFF7C7A75);
    }

    /** A scrollbar whose thumb covers {@code shown} of the list and stands at {@code position} from 0 to 1. */
    static void scrollbar(GuiGraphicsExtractor g, int x, int y, int height, double shown, double position) {
        slot(g, x, y, 10, height, false);
        int thumb = Math.max(12, (int) Math.round((height - 2) * Math.min(1, shown)));
        int top = y + 1 + (int) Math.round((height - 2 - thumb) * position);
        g.fill(x + 1, top, x + 9, top + thumb, 0xFF5A5A65);
        bevel(g, x + 1, top, 8, thumb, 0xFF7C7C89, 0xFF33333A);
    }

    /** The background of a tooltip; its border lies one pixel inside. */
    static void tooltip(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        g.fill(x, y, x + width, y + height, TIP_BACKGROUND);
        g.outline(x + 1, y + 1, width - 2, height - 2, TIP_BORDER);
    }

    /** A key as a keyboard cap, 13 pixels high; returns its width. */
    static int cap(GuiGraphicsExtractor g, Font font, String key, int x, int y) {
        int width = capWidth(font, key);
        g.fill(x, y, x + width, y + 13, INK);
        g.fill(x + 1, y + 1, x + width - 1, y + 12, 0xFF3A3A42);
        g.fill(x + 1, y + 1, x + width - 1, y + 2, 0xFF6D6D79);
        g.fill(x + 1, y + 10, x + width - 1, y + 12, 0xFF1B1B20);
        g.text(font, key, x + 4, y + 2, TITLE, false);
        return width;
    }

    static int capWidth(Font font, String key) {
        return font.width(key) + 7;
    }

    /** A tag with a strip of barrier tape, 13 pixels high: what it stands by is still being tried out. */
    static void badge(GuiGraphicsExtractor g, Font font, Component text, int x, int y) {
        int width = badgeWidth(font, text);
        // The corner pixels are cut, as on the game's items.
        g.fill(x + 1, y, x + width - 1, y + 13, GOLD);
        g.fill(x, y + 1, x + width, y + 12, GOLD);
        g.fill(x + 1, y + 1, x + width - 1, y + 12, CHOSEN);
        for (int i = 0; i < 5; i++)
            for (int j = 0; j < 11; j++)
                g.fill(x + 1 + i, y + 1 + j, x + 2 + i, y + 2 + j, (i + j) / 3 % 2 == 0 ? GOLD : INK);
        g.text(font, text, x + 10, y + 3, CHOSEN_TEXT, true);
    }

    static int badgeWidth(Font font, Component text) {
        return font.width(text) + 15;
    }

    /** Behind the picked line of a menu. */
    static void picked(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        g.fill(x, y, x + width, y + height, CHOSEN);
        g.outline(x, y, width, height, GOLD);
    }

    /** A place in the hotbar; the current one is framed in white. */
    static void hotbarSlot(GuiGraphicsExtractor g, int x, int y, boolean current) {
        g.fill(x, y, x + HOTBAR_SLOT, y + HOTBAR_SLOT, 0xC7101013);
        g.fill(x + 1, y + 1, x + HOTBAR_SLOT - 1, y + 2, 0x66000000);
        g.fill(x + 1, y + 2, x + 2, y + HOTBAR_SLOT - 1, 0x66000000);
        g.outline(x, y, HOTBAR_SLOT, HOTBAR_SLOT, 0xFF6B6B74);
        if (!current) return;
        g.outline(x - 1, y - 1, HOTBAR_SLOT + 2, HOTBAR_SLOT + 2, 0xFFF2F2F2);
        g.outline(x - 2, y - 2, HOTBAR_SLOT + 4, HOTBAR_SLOT + 4, 0xFFF2F2F2);
    }

    /** Text with a dark outline, readable over an icon; {@code right} and {@code bottom} are where it ends. */
    static void digit(GuiGraphicsExtractor g, Font font, String text, int right, int bottom) {
        digit(g, font, text, right, bottom, TITLE);
    }

    static void digit(GuiGraphicsExtractor g, Font font, String text, int right, int bottom, int color) {
        int x = right - font.width(text), y = bottom - 8;
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++) if (dx != 0 || dy != 0) g.text(font, text, x + dx, y + dy, INK, false);
        g.text(font, text, x, y, color, false);
    }

    /**
     * The plate of a name on the map, in interface pixels: its color, the room beside the text, its height, how far
     * it starts above its point and where the text starts in it. PNG pictures draw it by the same numbers.
     */
    static final int LABEL_PLATE = 0x8C0A0A0C, LABEL_PAD = 3, LABEL_HEIGHT = 11, LABEL_RISE = 5, LABEL_TEXT_TOP = 2;

    /** A name on the map, centred on a point; the chosen one has a gold ring. */
    static void mapLabel(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color, boolean chosen) {
        int width = font.width(text) + 2 * LABEL_PAD, left = x - width / 2, top = y - LABEL_RISE;
        g.fill(left, top, left + width, top + LABEL_HEIGHT, chosen ? 0xD90A0A0C : LABEL_PLATE);
        if (chosen) g.outline(left - 1, top - 1, width + 2, LABEL_HEIGHT + 2, GOLD);
        g.text(font, text, left + LABEL_PAD, top + LABEL_TEXT_TOP, color, true);
    }

    /** A size on a side of the selection, centred on a point. */
    static void edgeLabel(GuiGraphicsExtractor g, Font font, String text, int x, int y) {
        int width = edgeLabelWidth(font, text), left = x - width / 2, top = y - 7;
        g.fill(left, top, left + width, top + 14, 0xFF5E5E69);
        g.fill(left + 1, top + 1, left + width - 1, top + 13, 0xFF0D0D10);
        g.text(font, text, left + 5, top + 3, TITLE, true);
    }

    static int edgeLabelWidth(Font font, String text) {
        return font.width(text) + 10;
    }

    /**
     * An area's color made light enough to read on a dark label: mixed with white until its relative luminance reaches
     * 0.45. Returns an opaque color.
     */
    static int readable(int rgb) {
        for (double white = 0; ; white += 0.05) {
            int mixed = 0;
            double luminance = 0;
            double[] weights = {0.2126, 0.7152, 0.0722};
            for (int i = 0; i < 3; i++) {
                int shift = 16 - 8 * i;
                int channel = (int) Math.round((rgb >> shift & 0xFF) * (1 - white) + 255 * white);
                mixed |= channel << shift;
                double s = channel / 255.0;
                luminance += weights[i] * (s <= 0.04045 ? s / 12.92 : Math.pow((s + 0.055) / 1.055, 2.4));
            }
            if (luminance >= 0.45) return 0xFF000000 | mixed;
        }
    }

    /** {@code text}, shortened with an ellipsis when it is wider than {@code width}. */
    static String fit(Font font, String text, int width) {
        if (font.width(text) <= width) return text;
        return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
    }

    private static void raised(
            GuiGraphicsExtractor g, int x, int y, int width, int height, int fill, int light, int dark) {
        g.fill(x, y, x + width, y + height, INK);
        g.fill(x + 1, y + 1, x + width - 1, y + height - 1, fill);
        bevel(g, x + 1, y + 1, width - 2, height - 2, light, dark);
    }

    /** One-pixel edges: {@code topLeft} on the left and top, {@code bottomRight} on the right and bottom. */
    private static void bevel(
            GuiGraphicsExtractor g, int x, int y, int width, int height, int topLeft, int bottomRight) {
        g.fill(x, y + height - 1, x + width, y + height, bottomRight);
        g.fill(x + width - 1, y, x + width, y + height, bottomRight);
        g.fill(x, y, x + width - 1, y + 1, topLeft);
        g.fill(x, y, x + 1, y + height - 1, topLeft);
    }

    /** A tooltip's lines: a title, then values, notes and gaps. */
    record Tip(Component title, int titleColor, List<Line> lines) {
        /** A label with its value at the right edge; a note has no value, a gap has neither. */
        record Line(Component label, Component value, int color) {
            static final Line GAP = new Line(null, null, 0);

            static Line value(Component label, String value) {
                return new Line(label, Component.literal(value), TIP_LABEL);
            }

            static Line note(Component text, int color) {
                return new Line(text, null, color);
            }

            private int width(Font font) {
                return label == null ? 0 : font.width(label) + (value == null ? 0 : 12 + font.width(value));
            }
        }

        private static final int LINE = 11, GAP_HEIGHT = 4;

        int width(Font font) {
            int width = font.width(title);
            for (Line line : lines) width = Math.max(width, line.width(font));
            return width + 12;
        }

        int height() {
            int height = 10 + LINE + 1;
            for (Line line : lines) height += line.label() == null ? GAP_HEIGHT : LINE;
            return height;
        }

        /** Where the line at {@code index} is written, from the tooltip's top. */
        int lineTop(int index) {
            int top = 6 + LINE + 1;
            for (int i = 0; i < index; i++) top += lines.get(i).label() == null ? GAP_HEIGHT : LINE;
            return top;
        }

        /** {@code lit} is the index of the line under the pointer, -1 for the title; -2 lights none. */
        void draw(GuiGraphicsExtractor g, Font font, int x, int y, int width, int lit) {
            tooltip(g, x, y, width, height());
            if (lit >= -1) {
                int row = y + (lit < 0 ? 6 : lineTop(lit)) - 1;
                g.fill(x + 3, row, x + width - 3, row + LINE, 0x30FFFFFF);
            }
            int top = y + 6;
            g.text(font, title, x + 6, top, titleColor, true);
            top += LINE + 1;
            for (Line line : lines) {
                if (line.label() == null) {
                    top += GAP_HEIGHT;
                    continue;
                }
                g.text(font, line.label(), x + 6, top, line.color(), true);
                if (line.value() != null)
                    g.text(font, line.value(), x + width - 6 - font.width(line.value()), top, TITLE, true);
                top += LINE;
            }
        }
    }

    /** One entry of the hints over the hotbar: a key and what it does. */
    record Hint(String key, Component action) {}

    static int hintsWidth(Font font, Component name, List<Hint> hints) {
        int width = 14 + font.width(name);
        for (Hint hint : hints) width += 10 + capWidth(font, hint.key()) + 4 + font.width(hint.action());
        return width;
    }

    /** The strip over the hotbar: the tool's name and what its keys do; {@code centerX} is its middle. */
    static void hints(GuiGraphicsExtractor g, Font font, Component name, List<Hint> hints, int centerX, int y) {
        int width = hintsWidth(font, name, hints);
        int x = centerX - width / 2;
        g.fill(x, y, x + width, y + 18, 0xB80A0A0C);
        x += 7;
        g.text(font, name, x, y + 5, GOLD, true);
        x += font.width(name);
        for (Hint hint : hints) {
            x += 10;
            x += cap(g, font, hint.key(), x, y + 2) + 4;
            g.text(font, hint.action(), x, y + 5, TITLE, true);
            x += font.width(hint.action());
        }
    }

    /** Where the buttons of an empty or failed state go, under its icon, title and lines. */
    static int stateButtonY(int top, int lines) {
        return top + 58 + 11 * lines;
    }

    /** An empty or failed state: a large icon, a line and its explanation in the middle of a window. */
    static void state(
            GuiGraphicsExtractor g, Font font, Rect r, int top, Item icon, Component title, List<String> lines) {
        int middle = r.x() + r.width() / 2;
        icon.draw(g, middle - 16, top, 32, Item.BANNER_COLOR, 1);
        g.text(font, title, middle - font.width(title) / 2, top + 39, TITLE, true);
        for (int i = 0; i < lines.size(); i++)
            g.text(font, lines.get(i), middle - font.width(lines.get(i)) / 2, top + 54 + 11 * i, MUTED, true);
    }

    /** The visible buttons side by side in the middle of the window. */
    static void stateButtons(Font font, Rect r, int y, SkinButton... buttons) {
        int width = -6;
        for (SkinButton button : buttons) if (button.visible) width += button.fittingWidth(font) + 6;
        int x = r.x() + (r.width() - width) / 2;
        for (SkinButton button : buttons) {
            if (!button.visible) continue;
            int wide = button.fittingWidth(font);
            ExactSelectionController.place(button, x, y, wide, 20);
            x += wide + 6;
        }
    }
}
