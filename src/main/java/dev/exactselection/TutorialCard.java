package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.Tutorial.Step;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

/**
 * What the tutorial shows: the offer in the middle of a dimmed map, a step's card where it is out of the way, and the
 * arrow and frame on what the step speaks of.
 */
final class TutorialCard {
    private static final int WIDTH = 230, NARROWEST = 140, OFFER = 260, TOP = 40, MARGIN = 16;
    private static final int LINE = 10, KEY_ROW = 15, TEXT_TOP = 26;
    /** How long the edge of the card of a new step flashes. */
    private static final long FLASH_MILLIS = 500;

    /** How much of its words a card shows, from all of them down to the title alone. */
    private enum Size {
        WHOLE,
        /** A step without its keys, the tools by their names, the first eight keys of the sheet. */
        SHORT,
        TITLE
    }

    /** Where a step's card stands, in the order they are tried. */
    private enum Spot {
        CENTER,
        RIGHT,
        LEFT
    }

    /** A key of the card: where it goes, from the card's corner, and its word cut to what room it has. */
    private record Placed(int x, int y, List<String> caps, String word) {}

    /** A line of the card between the parts: a slot of the hotbar and what it is for. */
    private record Tool(SkinButton slot, List<FormattedCharSequence> lines) {}

    private final Tutorial tutorial;
    private final ExactSelectionController ui;

    private Tutorial.Content content;
    private List<FormattedCharSequence> text = List.of(), footer = List.of();
    private final List<Placed> keys = new ArrayList<>();
    private List<Tool> tools = List.of();
    private List<SkinButton> names = List.of();
    /** Where the keys, or the tools, start and the footer's words, from the card's top. */
    private int blockTop, footerTop;
    /** Kept while the step lasts and the place is free: the card does not hop about. */
    private Spot spot;

    private long flashAt;

    TutorialCard(Tutorial tutorial) {
        this.tutorial = tutorial;
        ui = tutorial.ui;
    }

    void newStep() {
        spot = null;
        flashAt = Util.getMillis();
    }

    /** Places the card and shows the buttons it has now. */
    void lay() {
        for (SkinButton button : tutorial.buttons()) button.visible = false;
        tutorial.rect = null;
        if (tutorial.step == null) {
            if (tutorial.offering()) layOffer();
        } else if (!tutorial.aside()) layStep();
    }

    private void layOffer() {
        Font font = ui.mc.font;
        content = tutorial.content();
        int width = Math.min(OFFER, ui.screen.width - 32);
        text = font.split(content.words(), width - 56);
        int head = Math.max(32, 14 + text.size() * LINE);
        int height = head + 64;
        Rect r = new Rect((ui.screen.width - width) / 2, Math.max(4, (ui.screen.height - height) / 2), width, height);
        tutorial.rect = r;
        show(tutorial.tutorialClose, r.right() - 20, r.y() + 5, 14, 14);
        show(tutorial.tutorialStart, r.x() + 8, r.y() + head + 14, width - 16, 20);
        show(tutorial.tutorialLater, r.x() + 8, r.y() + head + 38, width - 16, 20);
    }

    private void layStep() {
        content = tutorial.content();
        Rect window = ui.dialog == Dialog.NONE ? null : ui.windows.dialogRect();
        Rect menu = ui.actionMenu.open ? ui.actionMenu.rect : null;
        // The free side of a window at an edge.
        int from = 4, to = ui.screen.width - 4;
        if (window != null) {
            if (window.x() + window.width() / 2 < ui.screen.width / 2) from = window.right() + 4;
            else to = window.x() - 4;
        }
        int wanted = tutorial.step == Step.KEYS ? OFFER : WIDTH;
        int width = Math.min(ui.screen.width - 8, Math.max(NARROWEST, Math.min(wanted, to - from)));
        int floor = ui.hotbar.strip != null
                ? ui.hotbar.strip.y() - 4
                : ui.hotbar.bar != null ? ui.hotbar.bar.y() - 4 : ui.screen.height - 4;
        Predicate<Rect> hard = r ->
                r.bottom() <= floor && (window == null || !window.overlaps(r)) && (menu == null || !menu.overlaps(r));
        Rect target = tutorial.target(), selection = selection();
        Predicate<Rect> offTarget = hard.and(r -> target == null || !target.overlaps(r));
        Predicate<Rect> clear = offTarget.and(r -> (selection == null || !selection.overlaps(r))
                && (ui.selectionTip.rect == null || !ui.selectionTip.rect.overlaps(r)));
        // The words matter most: only what cannot stand beside everything covers the selection, and then shrinks.
        Rect r = find(Size.WHOLE, width, from, to, clear);
        if (r == null) r = find(Size.WHOLE, width, from, to, offTarget);
        for (Size size : Size.values()) if (r == null) r = find(size, width, from, to, hard);
        if (r == null) {
            int height = measure(Size.TITLE, width);
            r = new Rect(x(Spot.CENTER, width, from, to), TOP, width, height);
            // With no room beside the open menu its rows matter more than the card; the arrow stays on the one meant.
            if (menu != null && menu.overlaps(r)) return;
        }
        tutorial.rect = r;
        arrange(r);
    }

    /** The first spot where a card of this size is welcome, the one it stands in now before the others. */
    private Rect find(Size size, int width, int from, int to, Predicate<Rect> welcome) {
        int height = measure(size, width);
        List<Spot> order = new ArrayList<>(List.of(Spot.values()));
        if (spot != null) {
            order.remove(spot);
            order.addFirst(spot);
        }
        for (Spot candidate : order) {
            Rect r = new Rect(x(candidate, width, from, to), TOP, width, height);
            if (welcome.test(r)) {
                spot = candidate;
                return r;
            }
        }
        return null;
    }

    private int x(Spot at, int width, int from, int to) {
        int x = switch (at) {
            case CENTER -> (from + to - width) / 2;
            case RIGHT -> ui.screen.width - width - (ui.dialog == Dialog.NONE ? MARGIN : 4);
            case LEFT -> MARGIN * 2;
        };
        return Math.max(4, Math.min(x, ui.screen.width - width - 4));
    }

    /** The finished selection on the screen, which the card should not cover. */
    private Rect selection() {
        SelectionBounds b = ui.state.bounds();
        MapBridge.Frame frame = ui.bridge.exactselection$frame();
        if (b == null || frame == null || ui.gesture != null || ui.state.phase() != SelectionState.Phase.SELECTED)
            return null;
        int left = (int) frame.screenX(b.minX()), top = (int) frame.screenY(b.minZ());
        int right = (int) frame.screenX((long) b.maxX() + 1), bottom = (int) frame.screenY((long) b.maxZ() + 1);
        return new Rect(left, top, right - left, bottom - top);
    }

    /** Takes the words the card shows at this size and returns its height with them. */
    private int measure(Size size, int width) {
        Font font = ui.mc.font;
        Step step = tutorial.step;
        boolean between = step == Step.REST && !tutorial.asksToEnable();
        boolean sheet = step == Step.KEYS;
        text = size != Size.TITLE && !sheet && !(between && size == Size.SHORT)
                ? font.split(content.words(), width - 16)
                : List.of();
        footer = sheet && size == Size.WHOLE ? font.split(content.words(), width - 16) : List.of();
        tools = between && size == Size.WHOLE ? tools(width) : List.of();
        names = between && size == Size.SHORT ? slots() : List.of();
        keys.clear();
        blockTop = TEXT_TOP + text.size() * LINE + (text.isEmpty() ? 0 : 3);
        int block = 0;
        for (Tool tool : tools) block += Math.max(18, tool.lines().size() * LINE + 4);
        block += (names.size() + 1) / 2 * 18;
        if (sheet && size != Size.TITLE)
            block = sheet(width, size == Size.WHOLE ? content.keys().size() : 8);
        else if (size == Size.WHOLE && !content.keys().isEmpty()) block = row(width);
        footerTop = blockTop + block;
        int height = footerTop + footer.size() * LINE + 4;
        return height + buttonRows(width);
    }

    /** The keys of a step one after another, on as many lines as they take. */
    private int row(int width) {
        Font font = ui.mc.font;
        int x = 0, y = 0, inner = width - 16;
        for (Tutorial.Key key : content.keys()) {
            int caps = capsWidth(key.caps());
            String word = Skin.fit(font, key.word().getString(), inner - caps - 4);
            int wide = caps + 4 + font.width(word);
            if (x > 0 && x + wide > inner) {
                x = 0;
                y += KEY_ROW;
            }
            keys.add(new Placed(x, y, key.caps(), word));
            x += wide + 9;
        }
        return y + KEY_ROW;
    }

    /** The sheet of keys in two columns, the second as far right as its longest line asks. */
    private int sheet(int width, int most) {
        Font font = ui.mc.font;
        List<Tutorial.Key> list =
                content.keys().subList(0, Math.min(most, content.keys().size()));
        int rows = (list.size() + 1) / 2, inner = width - 16, left = 0, right = 0;
        for (int i = 0; i < list.size(); i++) {
            int wide =
                    capsWidth(list.get(i).caps()) + 4 + font.width(list.get(i).word());
            if (i < rows) left = Math.max(left, wide);
            else right = Math.max(right, wide);
        }
        int second = left + 8 + right <= inner ? inner - right : inner / 2;
        for (int i = 0; i < list.size(); i++) {
            Tutorial.Key key = list.get(i);
            int room = (i < rows ? second - 6 : inner - second) - capsWidth(key.caps()) - 4;
            keys.add(new Placed(
                    i < rows ? 0 : second,
                    i % rows * KEY_ROW,
                    key.caps(),
                    Skin.fit(font, key.word().getString(), room)));
        }
        return rows * KEY_ROW + 3;
    }

    private int capsWidth(List<String> caps) {
        int width = -2;
        for (String cap : caps) width += Skin.capWidth(ui.mc.font, cap) + 2;
        return width;
    }

    private List<Tool> tools(int width) {
        Hotbar bar = ui.hotbar;
        List<Tool> lines = new ArrayList<>();
        lines.add(tool(width, bar.polygonModeButton, "tutorial_rest_contour", "tool_contour"));
        lines.add(tool(width, bar.rulerButton, "tutorial_rest_ruler", "tool_ruler"));
        if (ui.brushTool.supported()) lines.add(tool(width, bar.brushButton, "tutorial_rest_brush", "tool_brush"));
        lines.add(tool(width, bar.selectionExportButton, "tutorial_rest_picture", "tool_picture"));
        lines.add(tool(width, bar.searchButton, "tutorial_rest_search", "tool_search"));
        return lines;
    }

    private Tool tool(int width, SkinButton slot, String key, String name) {
        return new Tool(slot, ui.mc.font.split(ui.tr(key, ui.tr(name)), width - 36));
    }

    private List<SkinButton> slots() {
        Hotbar bar = ui.hotbar;
        List<SkinButton> slots = new ArrayList<>(List.of(bar.polygonModeButton, bar.rulerButton));
        if (ui.brushTool.supported()) slots.add(bar.brushButton);
        slots.add(bar.selectionExportButton);
        slots.add(bar.searchButton);
        return slots;
    }

    /** Whether the two buttons between the parts fit side by side. */
    private boolean sideBySide(int width) {
        Font font = ui.mc.font;
        return tutorial.tutorialTry.fittingWidth(font) + 4 + tutorial.tutorialEnough.fittingWidth(font) <= width - 16;
    }

    /** The height of what stands under the words: the progress and the buttons. */
    private int buttonRows(int width) {
        if (tutorial.asksToEnable()) return 4;
        int remove = tutorial.step.part == null && !tutorial.practice().isEmpty() ? 22 : 0;
        if (tutorial.step == Step.REST) return remove + (sideBySide(width) ? 24 : 46);
        return remove + 24;
    }

    private void arrange(Rect r) {
        Font font = ui.mc.font;
        show(tutorial.tutorialClose, r.right() - 20, r.y() + 5, 14, 14);
        if (tutorial.asksToEnable()) return;
        int bottom = r.bottom() - 24, inner = r.width() - 16;
        if (tutorial.step == Step.REST) {
            if (sideBySide(r.width())) {
                int first = tutorial.tutorialTry.fittingWidth(font);
                show(tutorial.tutorialTry, r.x() + 8, bottom, first, 18);
                show(tutorial.tutorialEnough, r.x() + 12 + first, bottom, inner - first - 4, 18);
            } else {
                show(tutorial.tutorialTry, r.x() + 8, bottom - 22, inner, 18);
                show(tutorial.tutorialEnough, r.x() + 8, bottom, inner, 18);
                bottom -= 22;
            }
        } else {
            SkinButton forward = tutorial.step == Step.KEYS ? tutorial.tutorialDone : tutorial.tutorialNext;
            int wide = Math.min(inner - 40, forward.fittingWidth(font));
            show(forward, r.right() - 8 - wide, bottom, wide, 18);
        }
        int practised = tutorial.step.part == null ? tutorial.practice().size() : 0;
        if (practised > 0) {
            tutorial.tutorialRemove.setMessage(ui.tr(practised > 1 ? "tutorial_remove_many" : "tutorial_remove"));
            show(tutorial.tutorialRemove, r.x() + 8, bottom - 22, inner, 18);
        }
    }

    private static void show(SkinButton button, int x, int y, int width, int height) {
        place(button, x, y, width, height);
        button.visible = true;
    }

    /** Below the card's buttons: the dimming and window of the offer, or the pointer and the card of a step. */
    void render(GuiGraphicsExtractor g) {
        Rect r = tutorial.rect;
        if (tutorial.step == null) {
            if (r == null) return;
            g.fill(0, 0, ui.screen.width, ui.screen.height, 0x90000000);
            renderOffer(g, r);
            return;
        }
        renderPointer(g);
        if (r != null) renderStep(g, r);
    }

    private void renderOffer(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        Skin.window(g, r.x(), r.y(), r.width(), r.height());
        g.outline(r.x() - 1, r.y() - 1, r.width() + 2, r.height() + 2, Skin.GOLD);
        content.icon().draw(g, r.x() + 8, r.y() + 10, 32, Item.BANNER_COLOR, 1);
        g.text(
                font,
                Skin.fit(font, content.title().getString(), r.width() - 70),
                r.x() + 48,
                r.y() + 10,
                Skin.GOLD,
                true);
        for (int i = 0; i < text.size(); i++)
            g.text(font, text.get(i), r.x() + 48, r.y() + 24 + i * LINE, Skin.TEXT, true);
    }

    private void renderStep(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        Skin.window(g, r.x(), r.y(), r.width(), r.height());
        g.outline(r.x() - 1, r.y() - 1, r.width() + 2, r.height() + 2, Skin.GOLD);
        long age = Util.getMillis() - flashAt;
        if (age < FLASH_MILLIS) {
            int color = (int) (230 * (FLASH_MILLIS - age) / FLASH_MILLIS) << 24 | 0xFFFFFF;
            g.outline(r.x() - 2, r.y() - 2, r.width() + 4, r.height() + 4, color);
            g.outline(r.x() - 3, r.y() - 3, r.width() + 6, r.height() + 6, color);
        }
        boolean done = tutorial.doneAt != 0 && ui.enabled();
        content.icon().draw(g, r.x() + 8, r.y() + 5);
        String title = Skin.fit(font, content.title().getString(), r.width() - 54 - (done ? 12 : 0));
        g.text(font, title, r.x() + 28, r.y() + 9, Skin.GOLD, true);
        if (done) check(g, r.x() + 32 + font.width(title), r.y() + 9);

        int y = r.y() + TEXT_TOP;
        for (FormattedCharSequence line : text) {
            g.text(font, line, r.x() + 8, y, Skin.TEXT, true);
            y += LINE;
        }
        for (Placed key : keys) {
            int x = r.x() + 8 + key.x(), top = r.y() + blockTop + key.y();
            for (String cap : key.caps()) x += Skin.cap(g, font, cap, x, top) + 2;
            g.text(font, key.word(), x + 2, top + 3, Skin.MUTED, true);
        }
        renderTools(g, r);
        for (int i = 0; i < footer.size(); i++)
            g.text(font, footer.get(i), r.x() + 8, r.y() + footerTop + i * LINE, Skin.PLACEHOLDER, true);
        renderProgress(g, r);
    }

    private void renderTools(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        int y = r.y() + blockTop;
        for (int i = 0; i < names.size(); i++) {
            SkinButton slot = names.get(i);
            // The longer names fall in the second column, which is the wider one.
            int second = (r.width() - 16) * 2 / 5, column = i % 2 == 0 ? second : r.width() - 16 - second;
            int left = r.x() + 8 + i % 2 * second, top = y + i / 2 * 18;
            slot.item.draw(g, left, top);
            Skin.digit(g, font, slot.digit, left + 18, top + 17);
            String name = Skin.fit(font, slot.getMessage().getString(), column - 22);
            g.text(font, name, left + 22, top + 4, Skin.TEXT, true);
        }
        for (Tool tool : tools) {
            tool.slot().item.draw(g, r.x() + 8, y);
            Skin.digit(g, font, tool.slot().digit, r.x() + 26, y + 17);
            for (int i = 0; i < tool.lines().size(); i++)
                g.text(font, tool.lines().get(i), r.x() + 30, y + 4 + i * LINE, Skin.TEXT, true);
            y += Math.max(18, tool.lines().size() * LINE + 4);
        }
    }

    /** A square for each step of the part and which one this is, left of the button. */
    private void renderProgress(GuiGraphicsExtractor g, Rect r) {
        Step step = tutorial.step;
        if (step.part == null || tutorial.asksToEnable()) return;
        Font font = ui.mc.font;
        int count = tutorial.path.size(), current = tutorial.path.indexOf(step);
        int squares = count * 8 - 2, room = tutorial.tutorialNext.getX() - r.x() - 14;
        String part = ui.tr(step.part == Tutorial.Part.BASICS ? "tutorial_basics" : "tutorial_tools")
                .getString();
        String label = ui.tr("tutorial_step", part, current + 1, count).getString();
        if (squares + 6 + font.width(label) > room)
            label = ui.tr("tutorial_count", current + 1, count).getString();
        int x = r.x() + 8, y = r.bottom() - 18;
        if (squares + 6 + font.width(label) <= room) {
            for (int i = 0; i < count; i++) {
                int color = i < current ? Skin.GREEN : i == current ? Skin.GOLD : 0xFF4A4A54;
                g.fill(x + i * 8, y, x + i * 8 + 6, y + 6, color);
            }
            x += squares + 6;
        }
        g.text(font, label, x, y - 1, Skin.MUTED, true);
    }

    /** A thick frame on the target, a ring leaving it, and an arrow at it. */
    private void renderPointer(GuiGraphicsExtractor g) {
        Rect t = tutorial.target(), card = tutorial.rect;
        if (t == null || card != null && card.overlaps(t)) return;
        long now = Util.getMillis();
        double wave = 0.5 + 0.5 * Math.cos(now % 1200 / 1200.0 * 2 * Math.PI);
        frame(g, grown(t, 4), 3, (int) (170 + 85 * wave) << 24 | Skin.GOLD & 0xFFFFFF);
        double phase = now % 1200 / 1200.0;
        frame(g, grown(t, 4 + (int) (phase * 8)), 1, (int) (210 * (1 - phase)) << 24 | Skin.GOLD & 0xFFFFFF);

        int bob = (int) Math.round(1.5 + 1.5 * Math.sin(now / 160.0));
        int cx = t.x() + t.width() / 2, cy = t.y() + t.height() / 2;
        // From above; from the side where there is no room, over a menu's own rows, and under Xaero's gear.
        // Over the hotbar it stays above the strip of keys, whose words lie between.
        Rect bar = ui.hotbar.bar, strip = ui.hotbar.strip;
        int top = strip != null && bar != null && bar.contains(cx, cy) ? Math.min(t.y(), strip.y() + 4) : t.y();
        Rect above = new Rect(cx - 6, top - 21, 12, 15);
        boolean saving = tutorial.step == Step.SAVE || tutorial.unsavedContour();
        boolean sideOnly = tutorial.asksToEnable() || saving && ui.actionMenu.open;
        if (!sideOnly && above.y() >= 2 && (card == null || !card.overlaps(above))) arrow(g, cx, top - 6 - bob, 0, 1);
        else if (t.right() + 22 < ui.screen.width) arrow(g, t.right() + 6 + bob, cy, -1, 0);
        else arrow(g, t.x() - 6 - bob, cy, 1, 0);
    }

    private static Rect grown(Rect r, int by) {
        return new Rect(r.x() - by, r.y() - by, r.width() + 2 * by, r.height() + 2 * by);
    }

    private static void frame(GuiGraphicsExtractor g, Rect r, int thick, int color) {
        g.fill(r.x(), r.y(), r.right(), r.y() + thick, color);
        g.fill(r.x(), r.bottom() - thick, r.right(), r.bottom(), color);
        g.fill(r.x(), r.y() + thick, r.x() + thick, r.bottom() - thick, color);
        g.fill(r.right() - thick, r.y() + thick, r.right(), r.bottom() - thick, color);
    }

    /** A gold arrow with a dark edge, its tip at {@code x, y}, pointing the way of {@code dx, dy}. */
    private static void arrow(GuiGraphicsExtractor g, int x, int y, int dx, int dy) {
        for (int[] edge : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}})
            shape(g, x + edge[0], y + edge[1], dx, dy, 0xFF141014);
        shape(g, x, y, dx, dy, Skin.GOLD);
    }

    private static void shape(GuiGraphicsExtractor g, int x, int y, int dx, int dy, int color) {
        // Six slices of the head widening away from the tip, then the shaft.
        for (int i = 0; i < 6; i++) bar(g, x, y, dx, dy, i, 1, i + 1, color);
        bar(g, x, y, dx, dy, 6, 7, 2, color);
    }

    /** A slice across the arrow: {@code back} from the tip, {@code deep} along it, {@code half} to each side. */
    private static void bar(
            GuiGraphicsExtractor g, int x, int y, int dx, int dy, int back, int deep, int half, int color) {
        if (dy != 0) {
            int near = y - dy * back, far = near - dy * deep;
            g.fill(x - half, Math.min(near, far), x + half, Math.max(near, far), color);
        } else {
            int near = x - dx * back, far = near - dx * deep;
            g.fill(Math.min(near, far), y - half, Math.max(near, far), y + half, color);
        }
    }

    /** By the pointer over the map: which corner the next click sets. */
    void renderCursor(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        if (tutorial.step != Step.SELECT
                || tutorial.doneAt != 0
                || !ui.enabled()
                || ui.dialog != Dialog.NONE
                || ui.actionMenu.open
                || ui.polygonTool.mode
                || ui.rulerTool.mode
                || ui.overInterface(mouseX, mouseY)
                || ui.overNativeWidget(mouseX, mouseY)) return;
        Font font = ui.mc.font;
        String label = ui.tr(
                        ui.state.phase() == SelectionState.Phase.PREVIEW ? "hint_second_corner" : "hint_first_corner")
                .getString();
        int width = Skin.edgeLabelWidth(font, label);
        int x = Math.max(width / 2 + 2, Math.min(mouseX + 10 + width / 2, ui.screen.width - width / 2 - 2));
        int y = mouseY + 28 < ui.screen.height ? mouseY + 19 : mouseY - 14;
        Skin.edgeLabel(g, font, label, x, y);
    }

    /** A small green check. */
    private static void check(GuiGraphicsExtractor g, int x, int y) {
        for (int i = 0; i < 3; i++) g.fill(x + i, y + 3 + i, x + i + 2, y + 5 + i, Skin.GREEN);
        for (int i = 0; i < 5; i++) g.fill(x + 3 + i, y + 5 - i, x + 5 + i, y + 7 - i, Skin.GREEN);
    }
}
