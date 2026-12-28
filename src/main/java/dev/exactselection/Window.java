package dev.exactselection;

import dev.exactselection.ExactSelectionController.Dialog;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * One window of the tool, as {@link Windows} sees it: its size and title, where Cancel leads, and what it shows,
 * places, draws and does with a click or the wheel. Each part of the interface describes its own windows.
 */
abstract class Window {
    /** How the window shares the screen with the map. */
    enum Mode {
        /** At the left edge; the map beside it can be moved and zoomed. */
        DOCKED,
        /** Drawn over the map itself, without a frame of its own. */
        ON_MAP,
        /** In the middle, over a map layer of its own and with the hotbar shown under it; the map waits. */
        MODAL
    }

    Mode mode() {
        return Mode.DOCKED;
    }

    /** The size the window wants; {@link Windows#dialogRect} fits it to the screen. */
    abstract int width();

    abstract int height();

    /** The most height the window grows to by clicks inside it: its place leaves room for that, so it stays put. */
    int grownHeight() {
        return height();
    }

    /** The translation key of the title. */
    abstract String title();

    /** What is written as the title; null for the text of {@link #title()}. */
    Component heading() {
        return null;
    }

    /** How far under a docked window's top its title is written. */
    int titleY() {
        return 9;
    }

    /** Whether a docked window's title row has room for the cross that closes it. */
    boolean closeCross() {
        return mode() == Mode.DOCKED;
    }

    /** Where a docked window starts when there is room, and the highest it may go. */
    int top() {
        return 75;
    }

    int minTop() {
        return 4;
    }

    /** Whether the window takes the pointer there: its tabs stand outside its frame. */
    boolean covers(Rect r, double x, double y) {
        return r.contains(x, y);
    }

    /** The window Cancel and Esc lead to. */
    Dialog returnTo() {
        return Dialog.NONE;
    }

    /** Makes the window's widgets visible; everything is hidden before each call. */
    void show() {}

    void layout(Rect r, int buttonY) {}

    /** Draws the body under the title. */
    void render(GuiGraphicsExtractor g, Rect r) {}

    /** What a docked window draws over its widgets and beside itself: tooltips, a dragged row. */
    void renderOver(GuiGraphicsExtractor g, Rect r) {}

    /** A left click that no widget took. */
    void click(MouseButtonEvent event, Rect r) {}

    void rightClick(MouseButtonEvent event, Rect r) {}

    /** The pointer while the left button is held after a press on the window, then where it was let go. */
    void drag(double x, double y) {}

    void release(double x, double y) {}

    /** A key before the map's own keys; true when the window used it. */
    boolean key(KeyEvent event) {
        return false;
    }

    /** One wheel step with the pointer at {@code x, y}. */
    void scroll(int step, Rect r, double x, double y) {}
}
