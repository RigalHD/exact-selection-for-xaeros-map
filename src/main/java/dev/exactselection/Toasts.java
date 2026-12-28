package dev.exactselection;

import dev.exactselection.ExactSelectionController.Dialog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** Messages about something done, stacked at the top right; one may offer to open a file or to undo. */
final class Toasts extends UiPart {
    private static final int WIDTH = 190, HEIGHT = 36, STEP = 40, TOP = 40, HIGHEST = 4, MARGIN = 16, LIMIT = 3;
    private static final long SHORT_LIFE = 6000, LONG_LIFE = 8000;

    static final class Toast {
        final Item item;
        final Component title, text, action;
        final Runnable run;
        long shownAt = Util.getMillis();
        /** The history step that the message's Undo takes back; null for a message without one. */
        SelectionHistory.Action step;

        private Toast(Item item, Component title, Component text, Component action, Runnable run) {
            this.item = item;
            this.title = title;
            this.text = text;
            this.action = action;
            this.run = run;
        }
    }

    final List<Toast> shown = new ArrayList<>();
    private long lastFrame = Util.getMillis();

    Toasts(ExactSelectionController ui) {
        super(ui);
    }

    /** {@code action} and {@code run} are null when the message offers nothing. */
    void show(Item item, Component title, Component text, Component action, Runnable run) {
        shown.add(new Toast(item, title, text, action, run));
        while (shown.size() > LIMIT) shown.remove(0);
    }

    /** Something was deleted as the latest undoable step, which the message can take back. */
    void deleted(int count) {
        undoable(Item.LAVA, ui.tr("toast_deleted", count), ui.tr("toast_can_undo"));
    }

    /** Announces the latest undoable step, which the message can take back. */
    void undoable(Item item, Component title, Component text) {
        SelectionHistory.Action step = ui.history.undoTop();
        show(item, title, text, ui.tr("toast_undo"), () -> {
            // A later change is not what the message offers to take back.
            if (ui.history.undoTop() == step) ui.undoStored();
        });
        shown.get(shown.size() - 1).step = step;
    }

    /** Every frame: old messages go away; the one under the pointer waits. */
    void tick(double mouseX, double mouseY) {
        long now = Util.getMillis();
        int hovered = indexAt(mouseX, mouseY);
        if (hovered >= 0) shown.get(hovered).shownAt += now - lastFrame;
        lastFrame = now;
        // An offer to undo goes as soon as its step is no longer the latest: it was undone, or something followed it.
        shown.removeIf(toast -> toast.step != null && ui.history.undoTop() != toast.step
                || now - toast.shownAt > (toast.action == null ? SHORT_LIFE : LONG_LIFE));
    }

    Rect rect(int index) {
        return new Rect(ui.screen.width - WIDTH - MARGIN, top() + index * STEP, WIDTH, HEIGHT);
    }

    /** The viewfinder's size and choices are not covered when the messages fit at the very top instead. */
    private int top() {
        // Under the tutorial's card where it reaches their side of the screen.
        Rect card = ui.tutorial.rect;
        if (card != null && card.right() > ui.screen.width - WIDTH - MARGIN) return Math.max(TOP, card.bottom() + 4);
        if (ui.dialog != Dialog.EXPORT || !coversViewfinder(TOP)) return TOP;
        return coversViewfinder(HIGHEST) ? TOP : HIGHEST;
    }

    private boolean coversViewfinder(int y) {
        Rect messages =
                new Rect(ui.screen.width - WIDTH - MARGIN, y, WIDTH, Math.max(1, shown.size()) * STEP - STEP + HEIGHT);
        return crosses(messages, ui.mapExport.sizeRect()) || crosses(messages, ui.mapExport.optionsRect());
    }

    private static boolean crosses(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    private int indexAt(double x, double y) {
        for (int i = 0; i < shown.size(); i++) if (rect(i).contains(x, y)) return i;
        return -1;
    }

    boolean over(double x, double y) {
        return indexAt(x, y) >= 0;
    }

    private Rect actionRect(Font font, Rect card, Component action) {
        int width = font.width(action);
        return new Rect(card.right() - 8 - width, card.y() + 12, width, 12);
    }

    /** True when the press was on a message, which then keeps it from what lies under. */
    boolean click(double x, double y, boolean left) {
        int index = indexAt(x, y);
        if (index < 0) return false;
        Toast toast = shown.get(index);
        if (left
                && toast.action != null
                && actionRect(ui.mc.font, rect(index), toast.action).contains(x, y)) {
            shown.remove(index);
            toast.run.run();
        }
        return true;
    }

    void render(GuiGraphicsExtractor g) {
        if (shown.isEmpty()) return;
        g.nextStratum();
        Font font = ui.mc.font;
        for (int i = 0; i < shown.size(); i++) {
            Toast toast = shown.get(i);
            Rect card = rect(i);
            Skin.window(g, card.x(), card.y(), card.width(), card.height());
            toast.item.draw(g, card.x() + 8, card.y() + 10);
            int room = card.width() - 38 - (toast.action == null ? 0 : font.width(toast.action) + 6);
            g.text(font, Skin.fit(font, toast.title.getString(), room), card.x() + 30, card.y() + 8, Skin.GOLD, true);
            g.text(font, Skin.fit(font, toast.text.getString(), room), card.x() + 30, card.y() + 19, Skin.TITLE, true);
            if (toast.action == null) continue;
            Rect action = actionRect(font, card, toast.action);
            g.text(font, toast.action, action.x(), action.y() + 2, Skin.GREEN, true);
            g.fill(action.x(), action.y() + 11, action.right(), action.y() + 12, Skin.GREEN);
        }
    }
}
