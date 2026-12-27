package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The dyes an area can take, as two rows of slots, and the picker of any color of one's own: a square of saturation
 * and brightness, a hue bar, the color's code and the last colors made this way. The picker opens as a popup over a
 * window, or lies inside the window that names a new area.
 */
final class ColorPick extends UiPart {
    static final int COLUMNS = 12, CELL = 18;
    /** The popup's size; its square is 214 x 64 and the hue bar below it 214 x 10. */
    static final int POPUP_WIDTH = 230, POPUP_HEIGHT = 124;

    private static final int MOST_RECENT = 4;

    /** Where the picker lies: the popup's frame, or its place inside a window. */
    private Rect base;

    /** A popup closes and hands its color on; a picker inside a window stays and hands on every color. */
    private boolean popup;
    /** Whether the square and the hue bar show; a low screen leaves only the code and the recent colors. */
    private boolean wheel;

    private Dialog owner;
    private IntConsumer done;
    private double hue, saturation, brightness;
    /** The color the popup opened with, so closing it unchanged writes nothing. */
    private int opened;
    /** What the held left button drags in the popup. */
    private enum Held {
        NONE,
        SQUARE,
        HUE
    }

    private Held held = Held.NONE;

    ColorPick(ExactSelectionController ui) {
        super(ui);
    }

    /** The slot of the dye at {@code index} in a grid whose corner is {@code x, y}. */
    static Rect dyeRect(int x, int y, int index) {
        return new Rect(x + index % COLUMNS * CELL, y + index / COLUMNS * CELL, CELL, CELL);
    }

    /** The dye under the pointer as a color, or -1. */
    static int dyeAt(int x, int y, double mouseX, double mouseY) {
        for (int i = 0; i < AreaPalette.COLORS.length; i++)
            if (dyeRect(x, y, i).contains(mouseX, mouseY)) return AreaPalette.COLORS[i];
        return -1;
    }

    void renderDyes(GuiGraphicsExtractor g, int x, int y, int current) {
        for (int i = 0; i < AreaPalette.COLORS.length; i++) {
            Rect r = dyeRect(x, y, i);
            Skin.slot(g, r.x(), r.y(), r.width(), r.height(), AreaPalette.COLORS[i] == current);
            Item.DYE.draw(g, r.x() + 1, r.y() + 1, Item.SIZE, AreaPalette.COLORS[i], 1);
        }
    }

    /** Whether the popup is open. */
    boolean isOpen() {
        return popup && shown();
    }

    /** A picker whose window is gone is gone with it: it must not be there when the window opens again. */
    void forgetClosed() {
        if (base == null || owner == ui.dialog) return;
        base = null;
        held = Held.NONE;
    }

    private boolean shown() {
        return base != null && owner == ui.dialog;
    }

    private boolean inside() {
        return !popup && shown();
    }

    Rect popup() {
        return isOpen() ? base : null;
    }

    /** Opens with its corner at {@code x, y}; {@code done} gets the color when the popup closes with a new one. */
    void open(int x, int y, int color, IntConsumer done) {
        base = new Rect(x, Math.max(4, Math.min(y, ui.screen.height - POPUP_HEIGHT - 4)), POPUP_WIDTH, POPUP_HEIGHT);
        popup = wheel = true;
        owner = ui.dialog;
        this.done = done;
        opened = color;
        held = Held.NONE;
        show(color);
    }

    /**
     * Lies inside the window at {@code x, y}, from the window's own layout: the square and hue bar at {@code y + 8}
     * with {@code wheel}, and the code row below them or in their place. {@code changed} gets each color picked.
     */
    void inside(int x, int y, boolean wheel, int color, IntConsumer changed) {
        boolean already = inside();
        base = new Rect(x, y, 232, POPUP_HEIGHT);
        popup = false;
        this.wheel = wheel;
        owner = ui.dialog;
        done = changed;
        // Not again on every layout: a gray has no hue of its own to come back to.
        if (!already) show(color);
    }

    /** Points the square, the bar and the code at a color. */
    void show(int color) {
        setColor(color);
        ui.setDialogValue(DialogField.HEX, AreaPalette.format(color));
    }

    /** Keeps a color of one's own among the recent ones. */
    void remember(int color) {
        if (AreaPalette.isDye(color)) return;
        ui.uiState.recentColors.remove((Integer) color);
        ui.uiState.recentColors.add(0, color);
        while (ui.uiState.recentColors.size() > MOST_RECENT) ui.uiState.recentColors.removeLast();
        ui.uiState.save();
    }

    private void setColor(int color) {
        double[] hsv = AreaPalette.toHsv(color);
        hue = hsv[0];
        saturation = hsv[1];
        brightness = hsv[2];
    }

    int color() {
        return AreaPalette.hsv(hue, saturation, brightness);
    }

    /** A code typed into the field. */
    void typed(String value) {
        int typed = AreaPalette.parse(value);
        if (!shown() || typed < 0) return;
        setColor(typed);
        if (inside()) done.accept(typed);
    }

    /** Closes and hands the chosen color on; a new one is remembered. */
    void apply() {
        if (!isOpen()) return;
        int chosen = color();
        close();
        if (chosen == opened) return;
        remember(chosen);
        done.accept(chosen);
    }

    /** Closes without taking the color. */
    void close() {
        base = null;
        held = Held.NONE;
        ui.focus(null);
    }

    private Rect square() {
        return new Rect(base.x() + 8, base.y() + 8, 214, 64);
    }

    private Rect bar() {
        return new Rect(base.x() + 8, base.y() + 79, 214, 10);
    }

    private Rect recent(int index) {
        return new Rect(base.right() - 8 - (MOST_RECENT - index) * CELL, base.y() + 98, CELL, CELL);
    }

    /** The "+" that opens the square and the bar where they have no room to lie. */
    private Rect plus() {
        return new Rect(base.x() + 66, base.y() + 98, CELL, CELL);
    }

    /** A press inside a window: true when it was on the picker inside it. */
    boolean press(double x, double y) {
        if (!inside()) return false;
        if (!wheel && plus().contains(x, y)) {
            int color = color();
            open(base.x(), ui.windows.dialogRect().y() + 48, color, done);
            return true;
        }
        held = !wheel ? Held.NONE : square().contains(x, y) ? Held.SQUARE : bar().contains(x, y) ? Held.HUE : Held.NONE;
        boolean taken = held != Held.NONE;
        drag(x, y);
        for (int i = 0; i < ui.uiState.recentColors.size(); i++)
            if (recent(i).contains(x, y)) {
                show(ui.uiState.recentColors.get(i));
                done.accept(color());
                taken = true;
            }
        return taken;
    }

    /** A press while the popup is open; a press beside it takes the color and closes. */
    void click(double x, double y, int button) {
        if (!base.contains(x, y)) {
            apply();
            return;
        }
        if (button != InputConstants.MOUSE_BUTTON_LEFT) return;
        held = square().contains(x, y) ? Held.SQUARE : bar().contains(x, y) ? Held.HUE : Held.NONE;
        drag(x, y);
        for (int i = 0; i < ui.uiState.recentColors.size(); i++)
            if (recent(i).contains(x, y)) {
                setColor(ui.uiState.recentColors.get(i));
                ui.setDialogValue(DialogField.HEX, AreaPalette.format(color()));
            }
    }

    void drag(double x, double y) {
        if (!shown() || held == Held.NONE) return;
        Rect square = square(), bar = bar();
        if (held == Held.SQUARE) {
            saturation = Math.max(0, Math.min(1, (x - square.x()) / (square.width() - 1)));
            brightness = 1 - Math.max(0, Math.min(1, (y - square.y()) / (square.height() - 1)));
        } else hue = Math.max(0, Math.min(1, (x - bar.x()) / (bar.width() - 1)));
        ui.setDialogValue(DialogField.HEX, AreaPalette.format(color()));
        if (inside()) done.accept(color());
    }

    void release() {
        held = Held.NONE;
    }

    /** Places the code field. */
    void layout() {
        if (!shown()) return;
        ui.show(true, ui.field(DialogField.HEX));
        place(ui.field(DialogField.HEX), base.x() + (popup ? 8 : 6), base.y() + 98, popup ? 58 : 54, 18);
    }

    void render(GuiGraphicsExtractor g) {
        if (!shown()) return;
        Font font = ui.mc.font;
        if (popup) Skin.window(g, base.x(), base.y(), base.width(), base.height());
        if (wheel) renderWheel(g);
        else {
            Rect plus = plus();
            Skin.slot(g, plus.x(), plus.y(), plus.width(), plus.height(), false);
            g.text(font, "+", plus.x() + (plus.width() - font.width("+")) / 2 + 1, plus.y() + 5, Skin.TEXT, true);
        }
        int labelStart = base.x() + (popup ? 72 : wheel ? 68 : 90);
        g.text(
                font,
                Skin.fit(font, ui.tr("color_recent").getString(), recent(0).x() - 4 - labelStart),
                labelStart,
                base.y() + 103,
                Skin.MUTED,
                true);
        for (int i = 0; i < MOST_RECENT; i++) {
            Rect r = recent(i);
            Skin.slot(g, r.x(), r.y(), r.width(), r.height(), false);
            if (i < ui.uiState.recentColors.size())
                g.fill(
                        r.x() + 2,
                        r.y() + 2,
                        r.right() - 2,
                        r.bottom() - 2,
                        0xFF000000 | ui.uiState.recentColors.get(i));
        }
    }

    private void renderWheel(GuiGraphicsExtractor g) {
        Rect square = square(), bar = bar();
        g.outline(square.x() - 2, square.y() - 2, square.width() + 4, square.height() + 4, 0xFF5E5E69);
        g.outline(square.x() - 1, square.y() - 1, square.width() + 2, square.height() + 2, 0xFF0B0B0D);
        // Each column runs from its saturation at full brightness down to black.
        for (int i = 0; i < square.width(); i++)
            g.fillGradient(
                    square.x() + i,
                    square.y(),
                    square.x() + i + 1,
                    square.bottom(),
                    0xFF000000 | AreaPalette.hsv(hue, i / (double) (square.width() - 1), 1),
                    0xFF000000);
        g.outline(bar.x() - 1, bar.y() - 1, bar.width() + 2, bar.height() + 2, 0xFF0B0B0D);
        for (int i = 0; i < bar.width(); i++)
            g.fill(
                    bar.x() + i,
                    bar.y(),
                    bar.x() + i + 1,
                    bar.bottom(),
                    0xFF000000 | AreaPalette.hsv(i / (double) bar.width(), 1, 1));
        int mx = square.x() + (int) Math.round(saturation * (square.width() - 1));
        int my = square.y() + (int) Math.round((1 - brightness) * (square.height() - 1));
        g.outline(mx - 3, my - 3, 7, 7, brightness > 0.5 ? 0xFF000000 : -1);
        int hx = bar.x() + (int) Math.round(hue * (bar.width() - 1));
        g.outline(hx - 2, bar.y() - 2, 5, bar.height() + 4, -1);
    }

    /** Esc leaves the popup without a color, Enter takes it; true when the popup was open. */
    boolean key(int key) {
        if (!isOpen()) return false;
        if (key == InputConstants.KEY_ESCAPE) close();
        else if (key != InputConstants.KEY_RETURN && key != InputConstants.KEY_NUMPADENTER) return false;
        else if (AreaPalette.parse(ui.field(DialogField.HEX).getValue()) < 0) ui.sayError("color_invalid");
        else apply();
        return true;
    }
}
