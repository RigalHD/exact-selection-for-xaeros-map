package dev.exactselection;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * A list of choices over everything, opened by a button; one at a time. A click beside it closes it and goes no
 * further.
 */
final class Dropdown extends UiPart {
    /**
     * One line of the list: its icon (or none), its text and what choosing it does; {@code rgb} colors a dye. With
     * {@code edit} a feather at its right end does that instead.
     */
    record Choice(Item icon, Component text, Runnable run, int rgb, Runnable edit) {
        Choice(Item icon, Component text, Runnable run, int rgb) {
            this(icon, text, run, rgb, null);
        }

        Choice(Item icon, Component text, Runnable run) {
            this(icon, text, run, Item.BANNER_COLOR, null);
        }
    }

    private static final int ROW = 19, MOST = 12;

    private List<Choice> choices = List.of();
    private Rect anchor;
    /** The window the list was opened in; it closes with it. */
    private Dialog owner;

    private int current, lit, scroll;

    Dropdown(ExactSelectionController ui) {
        super(ui);
    }

    /** Opens under {@code anchor}, or above it with no room below; {@code current} is chosen already, -1 for none. */
    void open(Rect anchor, List<Choice> choices, int current) {
        this.anchor = anchor;
        this.choices = choices;
        this.current = current;
        lit = Math.max(0, current);
        scroll = Math.max(0, Math.min(current - shownRows() / 2, choices.size() - shownRows()));
        owner = ui.dialog;
    }

    boolean isOpen() {
        return anchor != null && owner == ui.dialog;
    }

    List<Choice> choices() {
        return isOpen() ? choices : List.of();
    }

    void close() {
        anchor = null;
        choices = List.of();
    }

    /** As many as the screen is high enough for, up to {@link #MOST}. */
    private int shownRows() {
        return Math.max(1, Math.min(choices.size(), Math.min(MOST, (ui.screen.height - 10) / ROW)));
    }

    /** Whether some choices are scrolled out of the list. */
    private boolean scrolls() {
        return choices.size() > shownRows();
    }

    Rect rect() {
        Font font = ui.mc.font;
        int width = anchor.width();
        boolean icons = choices.stream().anyMatch(c -> c.icon() != null);
        boolean editable = choices.stream().anyMatch(c -> c.edit() != null);
        for (Choice choice : choices)
            width = Math.max(
                    width,
                    font.width(choice.text()) + (icons ? 24 : 8) + 8 + (editable ? ROW : 0) + (scrolls() ? 10 : 0));
        width = Math.min(width, ui.screen.width - 8);
        int height = shownRows() * ROW + 2;
        int x = Math.max(4, Math.min(anchor.x(), ui.screen.width - width - 4));
        int y = anchor.bottom();
        if (y + height > ui.screen.height - 4) y = anchor.y() - height;
        return new Rect(x, Math.max(4, y), width, height);
    }

    /** The feather of the choice at {@code index}; null when it has none or is scrolled out. */
    Rect editRect(int index) {
        Rect row = choiceRect(index);
        if (row == null || choices.get(index).edit() == null) return null;
        int right = row.right() - (scrolls() ? 10 : 0);
        return new Rect(right - ROW, row.y(), ROW, ROW);
    }

    boolean over(double x, double y) {
        return isOpen() && rect().contains(x, y);
    }

    /** The place of the choice at {@code index} on screen, null while it is scrolled out. */
    Rect choiceRect(int index) {
        if (!isOpen() || index < scroll || index >= scroll + shownRows()) return null;
        Rect r = rect();
        return new Rect(r.x() + 1, r.y() + 1 + (index - scroll) * ROW, r.width() - 2, ROW);
    }

    /** True when the list was open: the press chooses, or only closes it. */
    boolean click(double x, double y, boolean left) {
        if (!isOpen()) return false;
        Rect r = rect();
        if (!r.contains(x, y)) close();
        else if (left) {
            int index = scroll + (int) ((y - r.y() - 1) / ROW);
            if (index >= 0 && index < choices.size()) {
                Rect feather = editRect(index);
                if (feather != null && feather.contains(x, y)) {
                    Runnable edit = choices.get(index).edit();
                    close();
                    edit.run();
                } else run(index);
            }
        }
        return true;
    }

    private void run(int index) {
        Choice choice = choices.get(index);
        close();
        choice.run().run();
    }

    void scroll(int step) {
        scroll = Math.max(0, Math.min(scroll - step, choices.size() - shownRows()));
    }

    /** True when the list was open; it takes every key then. */
    boolean key(int key) {
        if (!isOpen()) return false;
        if (key == InputConstants.KEY_ESCAPE) close();
        else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) run(lit);
        else if (key == InputConstants.KEY_UP || key == InputConstants.KEY_DOWN) {
            lit = Math.floorMod(lit + (key == InputConstants.KEY_UP ? -1 : 1), choices.size());
            if (lit < scroll) scroll = lit;
            if (lit >= scroll + shownRows()) scroll = lit - shownRows() + 1;
        }
        return true;
    }

    void render(GuiGraphicsExtractor g, double mouseX, double mouseY) {
        if (!isOpen()) return;
        Font font = ui.mc.font;
        Rect r = rect();
        g.fill(r.x(), r.y(), r.right(), r.bottom(), 0xFF0B0B0D);
        int width = r.width() - 2 - (scrolls() ? 10 : 0);
        for (int i = scroll; i < scroll + shownRows(); i++) {
            Choice choice = choices.get(i);
            int y = r.y() + 1 + (i - scroll) * ROW;
            boolean hovered = mouseX >= r.x() + 1 && mouseX < r.x() + 1 + width && mouseY >= y && mouseY < y + ROW;
            Skin.row(g, r.x() + 1, y, width, ROW, i == current, hovered || i == lit);
            int x = r.x() + 5;
            if (choice.icon() != null) {
                choice.icon().draw(g, x, y + 1, Item.SIZE, choice.rgb(), 1);
                x += 20;
            }
            Rect feather = editRect(i);
            if (feather != null) {
                if (feather.contains(mouseX, mouseY))
                    Skin.picked(g, feather.x(), feather.y(), feather.width(), feather.height());
                Item.FEATHER.draw(g, feather.x() + 1, feather.y() + 1);
            }
            g.text(
                    font,
                    Skin.fit(font, choice.text().getString(), (feather != null ? feather.x() : r.x() + width) - x - 3),
                    x,
                    y + 6,
                    i == current ? Skin.CHOSEN_TEXT : Skin.TEXT,
                    true);
        }
        if (scrolls())
            Skin.scrollbar(
                    g,
                    r.right() - 11,
                    r.y() + 1,
                    r.height() - 2,
                    shownRows() / (double) choices.size(),
                    scroll / (double) (choices.size() - shownRows()));
        for (int i = scroll; i < scroll + shownRows(); i++) {
            Rect feather = editRect(i);
            if (feather == null || !feather.contains(mouseX, mouseY)) continue;
            Skin.Tip tip = new Skin.Tip(ui.tr("group_edit"), Skin.TITLE, List.of());
            int wide = tip.width(font);
            int tipX = (int) mouseX + 12;
            if (tipX + wide > ui.screen.width - 4) tipX = (int) mouseX - 12 - wide;
            tip.draw(g, font, tipX, Math.max(4, (int) mouseY - 12), wide, -2);
        }
    }
}
