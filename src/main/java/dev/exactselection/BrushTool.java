package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;
import static dev.exactselection.SelectionTip.formatNumber;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

/**
 * The magic brush: a click on the map takes the water or the ground around it as a contour. Its window says how, and
 * has the one slider of how much land to take.
 */
final class BrushTool extends UiPart {
    /** The widest square around a click that is searched, and how long its regions are waited for. */
    private static final int MOST = 1024;

    private static final long WAIT_MILLIS = 5000;
    /** Corners that change the shape by no more than this many blocks of area are dropped. */
    private static final double DETAIL = 2;

    private static final int LINE = 10;

    SkinButton brushSave, brushEdit;

    private boolean supported = BrushReader.supported();
    /** The block clicked last and the square around it that is searched. */
    private int clickX, clickZ, x0, z0, width, length;
    /** When the reading of the map began to wait for its regions; 0 when it does not wait. */
    private long waitingSince;
    /** The map around the last click, and the reach its shape was last made with. */
    private BrushMap map;

    private int applied;
    /** What the last click that gave a contour covered, and that contour. */
    private BrushFill fill;

    private PolygonGeometry taken;
    private boolean onWater, failed, sliding;
    /** The selection when the slider was taken: its whole drag is one step of undo. */
    private SelectionState.Snapshot before;

    /** Where the parts of the window stand, from its top. */
    private record Plan(
            List<FormattedCharSequence> help, int label, int track, int values, int notes, int buttons, int height) {}

    final Window window = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            return plan().height;
        }

        @Override
        String title() {
            return "brush_title";
        }

        @Override
        void show() {
            ui.show(true, brushSave, brushEdit);
        }

        @Override
        void layout(Rect r, int buttonY) {
            int y = r.y() + plan().buttons;
            place(brushSave, r.x() + 8, y, 104, 20);
            place(brushEdit, r.x() + 116, y, r.width() - 124, 20);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderBrush(g, r);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            if (slidable() && track(r).contains(ui.lastMouseX, ui.lastMouseY) && !sliding) sliderTip(g);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            if (!slidable() || !track(r).contains(event.x(), event.y())) return;
            sliding = true;
            before = ui.historyBase();
            slide(event.x(), r);
        }

        @Override
        void drag(double x, double y) {
            if (sliding) slide(x, ui.windows.dialogRect());
        }

        @Override
        void release(double x, double y) {
            if (!sliding) return;
            slide(x, ui.windows.dialogRect());
            tick();
            finishSlide();
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            if (!slidable() || !track(r).contains(x, y)) return;
            ui.uiState.brushReach = clamp(ui.uiState.brushReach + step * 5);
            ui.uiState.save();
            tick();
        }

        @Override
        boolean key(KeyEvent event) {
            boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
            if (!enter || !current() || ui.screen.getFocused() instanceof Button) return false;
            ui.hotbar.quickSave();
            return true;
        }
    };

    BrushTool(ExactSelectionController ui) {
        super(ui);
    }

    boolean supported() {
        return supported;
    }

    /** Opens the brush's window, putting the other tools away. */
    void open() {
        if (!supported) return;
        if (ui.polygonTool.mode) ui.polygonTool.togglePolygonMode();
        if (ui.rulerTool.mode) ui.rulerTool.setRulerMode(false);
        // A frame half drawn is given up, as the contour tool does.
        if (ui.state.phase() == SelectionState.Phase.PREVIEW
                && !(ui.gesture instanceof MapGesture.Corners corners && corners.cancel(ui.gestureHost)))
            ui.state.reset();
        ui.windows.openDialog(Dialog.BRUSH);
    }

    /** The slider was let go, or its window closed under it: the drag becomes one step of undo. */
    void finishSlide() {
        if (!sliding) return;
        sliding = false;
        ui.commitSelection(before, ui.state.snapshot(), "brush");
        ui.uiState.save();
    }

    /** Forgets the last click. */
    void reset() {
        map = null;
        fill = null;
        taken = null;
        waitingSince = 0;
        onWater = failed = sliding = false;
        ui.message = "";
    }

    /** Whether the selection is still the contour the last click took. */
    boolean current() {
        return taken != null && taken.equals(ui.state.geometry());
    }

    /** A click on the map: searches the part of it that is seen, but no more than {@link #MOST} blocks across. */
    void click(double x, double y) {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || !supported) return;
        clickX = (int) Math.floor(frame.worldX(x));
        clickZ = (int) Math.floor(frame.worldZ(y));
        // The square holds the clicked block whatever the point.
        x0 = Math.min(clickX, Math.max((int) Math.floor(frame.worldX(0)), clickX - MOST / 2));
        z0 = Math.min(clickZ, Math.max((int) Math.floor(frame.worldZ(0)), clickZ - MOST / 2));
        int x1 = Math.max(clickX, Math.min((int) Math.floor(frame.worldX(ui.screen.width)), clickX + MOST / 2 - 1));
        int z1 = Math.max(clickZ, Math.min((int) Math.floor(frame.worldZ(ui.screen.height)), clickZ + MOST / 2 - 1));
        width = x1 - x0 + 1;
        length = z1 - z0 + 1;
        map = null;
        fill = null;
        taken = null;
        onWater = failed = false;
        waitingSince = Util.getMillis();
        tick();
    }

    /** Each frame the window is open: reads the map once its regions are in, and follows the slider. */
    void tick() {
        try {
            if (waitingSince != 0) {
                var processor = ui.bridge.exactselection$processor();
                if (!BrushReader.ready(processor, x0, z0, width, length)
                        && Util.getMillis() - waitingSince < WAIT_MILLIS) return;
                waitingSince = 0;
                map = BrushReader.read(processor, x0, z0, width, length);
                onWater = map.kind[map.index(clickX, clickZ)] == BrushMap.WATER;
                take();
            } else if (map != null && applied != ui.uiState.brushReach) take();
        } catch (LinkageError e) {
            LOG.warn("The brush cannot read this version of the World Map", e);
            supported = false;
            ui.windows.cancelDialog();
            ui.say("brush_unsupported");
        }
    }

    private void take() {
        applied = ui.uiState.brushReach;
        BrushFill next = BrushFill.from(map, clickX, clickZ, applied);
        PolygonGeometry shape = next == null ? null : BrushOutline.of(map, next, DETAIL);
        failed = shape == null;
        // A click that gives nothing leaves what was selected.
        if (failed) return;
        fill = next;
        taken = shape;
        SelectionState.Snapshot old = ui.historyBase();
        ui.state.setGeometry(shape);
        ui.state.detach();
        ui.gesture = null;
        if (!sliding) ui.commitSelection(old, ui.state.snapshot(), "brush");
        ui.updateSelection();
    }

    private void editPoints() {
        ui.windows.cancelDialog();
        if (!ui.polygonTool.mode) ui.polygonTool.togglePolygonMode();
    }

    /** A click on water takes all of it: there is nothing to set. */
    private boolean slidable() {
        return !onWater;
    }

    private static int clamp(int reach) {
        return Math.max(0, Math.min(BrushFill.UP_TO_WATER, reach));
    }

    private void slide(double x, Rect r) {
        Rect track = track(r);
        ui.uiState.brushReach =
                clamp((int) Math.round((x - track.x() - 4) / (track.width() - 8) * BrushFill.UP_TO_WATER));
    }

    Rect track(Rect r) {
        return new Rect(r.x() + 16, r.y() + plan().track, r.width() - 32, 14);
    }

    /** What happened with the last click, a line or two each. */
    private List<Component> notes() {
        List<Component> notes = new ArrayList<>();
        if (waitingSince != 0) notes.add(ui.tr("brush_reading"));
        else if (failed) notes.add(ui.tr("brush_failed"));
        else if (current()) {
            if (fill.cut) notes.add(ui.tr("brush_cut"));
            if (fill.unexplored) notes.add(ui.tr("brush_unexplored"));
            if (fill.islands > 0) notes.add(ui.tr(onWater ? "brush_islands" : "brush_lakes"));
        }
        return notes;
    }

    private List<FormattedCharSequence> wrapped(List<Component> texts) {
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component text : texts) lines.addAll(ui.mc.font.split(text, Windows.DOCKED_WIDTH - 16));
        return lines;
    }

    private Plan plan() {
        List<FormattedCharSequence> help =
                wrapped(List.of(ui.tr("brush_on_water"), ui.tr("brush_on_slope"), ui.tr("brush_on_flat")));
        int notes = wrapped(notes()).size();
        // On a low screen the explanation gives way to what the click says.
        if (plan(help, notes).height > ui.screen.height - 8) help = List.of();
        return plan(help, notes);
    }

    private static Plan plan(List<FormattedCharSequence> help, int noteLines) {
        int label = 40 + help.size() * LINE + 4;
        int track = label + 11;
        int values = track + 14 + 3 + 14;
        int notes = values + 2 * LINE + 2;
        int buttons = notes + noteLines * LINE + 3;
        return new Plan(help, label, track, values, notes, buttons, buttons + 28);
    }

    private void renderBrush(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        Plan plan = plan();
        int x = r.x() + 8, y = r.y();
        g.text(font, ui.tr("brush_click"), x, y + 28, Skin.TITLE, true);
        for (int i = 0; i < plan.help.size(); i++)
            g.text(font, plan.help.get(i), x, y + 40 + i * LINE, Skin.MUTED, true);
        int color = slidable() ? Skin.TEXT : Skin.PLACEHOLDER;
        g.text(font, ui.tr("brush_reach"), x, y + plan.label, color, true);
        Rect track = track(r);
        Skin.slider(
                g,
                track.x(),
                track.y(),
                track.width(),
                track.height(),
                ui.uiState.brushReach / (double) BrushFill.UP_TO_WATER,
                slidable() ? 0x59A85A : 0x55555F,
                sliding);
        int legend = track.bottom() + 3;
        g.text(font, ui.tr("brush_less"), track.x(), legend, Skin.PLACEHOLDER, true);
        Component all = ui.tr("brush_to_water");
        g.text(font, all, track.right() - font.width(all), legend, Skin.PLACEHOLDER, true);
        value(g, r, y + plan.values, "tip_area", current() ? shown(formatNumber(taken.area())) : "—");
        value(
                g,
                r,
                y + plan.values + LINE,
                "brush_points",
                current() ? Integer.toString(taken.vertices().size()) : "—");
        List<FormattedCharSequence> notes = wrapped(notes());
        for (int i = 0; i < notes.size(); i++)
            g.text(font, notes.get(i), x, y + plan.notes + i * LINE, failed ? Skin.RED : Skin.GOLD, true);
    }

    private void value(GuiGraphicsExtractor g, Rect r, int y, String label, String value) {
        Font font = ui.mc.font;
        g.text(font, ui.tr(label), r.x() + 8, y, Skin.MUTED, true);
        g.text(font, value, r.right() - 8 - font.width(value), y, Skin.TEXT, true);
    }

    private void sliderTip(GuiGraphicsExtractor g) {
        Font font = ui.mc.font;
        List<Skin.Tip.Line> lines = new ArrayList<>();
        for (String key : new String[] {"brush_tip_less", "brush_tip_more", "brush_tip_top"})
            lines.add(Skin.Tip.Line.note(ui.tr(key), Skin.TEXT));
        Skin.Tip tip = new Skin.Tip(ui.tr("brush_reach"), Skin.TITLE, lines);
        int wide = tip.width(font);
        int x = Math.min((int) ui.lastMouseX + 12, ui.screen.width - 4 - wide);
        int y = Math.min((int) ui.lastMouseY + 12, ui.screen.height - 4 - tip.height());
        tip.draw(g, font, Math.max(4, x), Math.max(4, y), wide, -2);
    }

    void updateWidgets() {
        brushSave.active = current() && ui.hotbar.canSave();
        brushEdit.active = current();
    }

    void createBrushWidgets() {
        brushSave = ui.add(
                SkinButton.of(Skin.Kind.PRIMARY, Item.EMERALD, ui.tr("brush_save"), button -> ui.hotbar.quickSave()));
        brushEdit = ui.add(SkinButton.of(Skin.Kind.NORMAL, Item.ROPE, ui.tr("brush_edit"), button -> editPoints()));
    }
}
