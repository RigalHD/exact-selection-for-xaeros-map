package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;
import static dev.exactselection.SelectionTip.formatNumber;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.BrushReader.Square;
import dev.exactselection.ExactSelectionController.Dialog;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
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
    /** How far from the click the search goes at first, by how much more where the shape runs on, and at most. */
    private static final int NEAR = 256, FURTHER = 512, FARTHEST = 1536;
    /** How long the next region is waited for. */
    private static final long WAIT_MILLIS = 5000;

    private static final int LINE = 10;

    SkinButton brushSave, brushEdit;

    /** Where the brush gets the map from; a check puts its own in. */
    interface Source {
        /** The cave layer the map shows now. */
        int layer();

        /** As {@link BrushReader#collect}. */
        int collect(Map<Long, BrushMap> read, Square square);
    }

    Source source = new Source() {
        @Override
        public int layer() {
            return ui.bridge.exactselection$processor().getCurrentCaveLayer();
        }

        @Override
        public int collect(Map<Long, BrushMap> read, Square square) {
            return BrushReader.collect(ui.bridge.exactselection$processor(), read, square);
        }
    };

    private boolean supported = BrushReader.supported();
    /** The block clicked last, and the part of the world around it that is searched. */
    private int clickX, clickZ;

    private Square square;
    /** The regions read since the click, null for those that have nothing, and the map made of them. */
    private final Map<Long, BrushMap> regions = new HashMap<>();

    private BrushMap map;
    /** When the last region came in, or the wait for them began; 0 when nothing is waited for. */
    private long waitingSince;
    /** How many regions were still missing then. */
    private int missing;
    /** The shape being worked out beside the game, null when none is. */
    private CompletableFuture<Result> work;
    /** Tells the latest of that work to stop: nothing will look at what it makes. */
    private AtomicBoolean cancelled = new AtomicBoolean();
    /** The cave layer the regions are read from. */
    private int layer;
    /** A region did not come in time, and the map was taken without it. */
    private boolean late;
    /** The selection the work began with: when it is another one by the end, the player went on without the brush. */
    private AreaGeometry expected;

    /** The reach the last shape was made with. */
    private int applied;
    /** What the last click that gave a contour covered, and that contour. */
    private BrushFill fill;

    private PolygonGeometry taken;
    private boolean onWater, failed, sliding;
    /** The selection before the click or the drag of the slider, until what came of it is one step of undo. */
    private SelectionState.Snapshot before;

    private record Result(BrushMap map, BrushFill fill, PolygonGeometry shape, int reach) {}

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
            Rect badge = badge(r);
            Skin.badge(g, ui.mc.font, ui.tr("brush_experimental"), badge.x(), badge.y());
            renderBrush(g, r);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            if (slidable() && track(r).contains(ui.lastMouseX, ui.lastMouseY) && !sliding) sliderTip(g);
            else if (badge(r).contains(ui.lastMouseX, ui.lastMouseY)) badgeTip(g);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            if (!slidable() || !track(r).contains(event.x(), event.y())) return;
            sliding = true;
            if (before == null) before = ui.historyBase();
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
            sliding = false;
            ui.uiState.save();
            tick();
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            if (!slidable() || !track(r).contains(x, y)) return;
            if (before == null) before = ui.historyBase();
            ui.uiState.brushReach = clamp(ui.uiState.brushReach + step * 5);
            ui.uiState.save();
            tick();
        }

        @Override
        boolean key(KeyEvent event) {
            boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
            if (!enter || !current() || busy() || ui.screen.getFocused() instanceof Button) return false;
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

    /** The window is closed: what the brush has taken so far stays, as one step of undo. */
    void leave() {
        if (sliding) ui.uiState.save();
        sliding = false;
        drop();
        waitingSince = 0;
        // The map that was read takes tens of megabytes.
        regions.clear();
        map = null;
        fill = null;
        commit();
    }

    private void commit() {
        if (before == null) return;
        SelectionState.Snapshot old = before;
        before = null;
        ui.commitSelection(old, ui.state.snapshot(), "brush");
    }

    /** Forgets the last click. */
    void reset() {
        regions.clear();
        map = null;
        fill = null;
        taken = null;
        drop();
        before = null;
        waitingSince = 0;
        onWater = failed = sliding = false;
        ui.message = "";
    }

    /** Whether the brush is still reading the map or working the shape out. */
    boolean busy() {
        return waitingSince != 0 || work != null;
    }

    /** Whether the selection is still the contour the last click took. */
    boolean current() {
        return taken != null && taken.equals(ui.state.geometry());
    }

    /** Clicks taken on the map, which the tutorial waits for. */
    int clicks;

    /** A click on the map: searches around it, on the screen or past it, as far as the shape goes. */
    void click(double x, double y) {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || !supported) return;
        clicks++;
        if (before == null) before = ui.historyBase();
        clickX = (int) Math.floor(frame.worldX(x));
        clickZ = (int) Math.floor(frame.worldZ(y));
        fill = null;
        taken = null;
        onWater = failed = false;
        begin();
        tick();
    }

    /** Starts the reading for the click, from near it. */
    private void begin() {
        square = new Square(clickX - NEAR, clickZ - NEAR, clickX + NEAR, clickZ + NEAR);
        regions.clear();
        map = null;
        late = false;
        drop();
        layer = source.layer();
        read();
    }

    private void drop() {
        cancelled.set(true);
        work = null;
    }

    private void read() {
        waitingSince = Util.getMillis();
        missing = Integer.MAX_VALUE;
        expected = ui.state.geometry();
    }

    /** Each frame the window is open: reads the map, works the shape out beside the game, and follows the slider. */
    void tick() {
        try {
            // Parts of two cave layers do not make one map.
            if (busy() && source.layer() != layer) begin();
            if (waitingSince != 0) collect();
            if (work != null && work.isDone()) finish();
            boolean moved = map != null && applied != ui.uiState.brushReach;
            if (moved && !busy()) {
                expected = ui.state.geometry();
                start(map);
            }
            if (!busy() && !sliding) commit();
        } catch (LinkageError e) {
            LOG.warn("The brush cannot read this version of the World Map", e);
            supported = false;
            ui.windows.cancelDialog();
            ui.say("brush_unsupported");
        }
    }

    private void collect() {
        int left = source.collect(regions, square);
        if (left < missing) {
            missing = left;
            waitingSince = Util.getMillis();
        }
        if (left > 0 && Util.getMillis() - waitingSince < WAIT_MILLIS) return;
        late |= BrushReader.giveUp(regions, square) > 0;
        waitingSince = 0;
        start(null);
    }

    /** Works out the shape on the map, or on one made of the regions when it is null. */
    private void start(BrushMap ready) {
        int x = clickX, z = clickZ, reach = ui.uiState.brushReach;
        Square around = square;
        List<BrushMap> parts = new ArrayList<>(regions.values());
        AtomicBoolean cancel = cancelled = new AtomicBoolean();
        work = CompletableFuture.supplyAsync(
                () -> {
                    BrushMap on = ready;
                    if (on == null) {
                        on = new BrushMap(
                                around.west(),
                                around.north(),
                                around.east() - around.west(),
                                around.south() - around.north());
                        for (BrushMap part : parts) if (part != null) on.copy(part);
                        on.ground();
                    }
                    if (cancel.get()) return null;
                    BrushFill next = BrushFill.from(on, x, z, reach);
                    if (cancel.get()) return null;
                    PolygonGeometry shape = next == null ? null : BrushOutline.of(on, next);
                    // The triangles are kept with the shape: the first frame that draws it does not wait for them. A
                    // shape about to be searched for further is never drawn.
                    if (shape != null
                            && !cancel.get()
                            && widened(around, next.cut, x, z).equals(around)) shape.triangulate();
                    return new Result(on, next, shape, reach);
                },
                Util.backgroundExecutor());
    }

    private void finish() {
        Result result;
        try {
            result = work.join();
        } catch (CompletionException e) {
            LOG.warn("The brush could not work out a shape", e);
            result = new Result(map, null, null, ui.uiState.brushReach);
        }
        work = null;
        map = result.map;
        applied = result.reach;
        if (!Objects.equals(expected, ui.state.geometry())) {
            before = null;
            return;
        }
        // Only the whole shape is shown: one cut by the square would flash up with straight sides.
        if (result.shape != null) {
            Square wider = widened(square, result.fill.cut, clickX, clickZ);
            if (!wider.equals(square)) {
                square = wider;
                read();
                return;
            }
        }
        failed = result.shape == null;
        // A click that gives nothing leaves what was selected.
        if (failed) return;
        onWater = map.kind[map.index(clickX, clickZ)] == BrushMap.WATER;
        fill = result.fill;
        taken = result.shape;
        ui.state.setGeometry(taken);
        ui.state.detach();
        ui.gesture = null;
        ui.updateSelection();
    }

    /**
     * The square with the sides that the shape ran into moved out, as far as a click at {@code x, z} may search; the
     * same square when none of them can.
     */
    static Square widened(Square square, boolean[] cut, int x, int z) {
        return new Square(
                cut[0] ? Math.max(x - FARTHEST, square.west() - FURTHER) : square.west(),
                cut[2] ? Math.max(z - FARTHEST, square.north() - FURTHER) : square.north(),
                cut[1] ? Math.min(x + FARTHEST, square.east() + FURTHER) : square.east(),
                cut[3] ? Math.min(z + FARTHEST, square.south() + FURTHER) : square.south());
    }

    private void editPoints() {
        ui.windows.cancelDialog();
        if (!ui.polygonTool.mode) ui.polygonTool.togglePolygonMode();
    }

    /** A click on water takes all of it: while that is selected there is nothing to set. */
    private boolean slidable() {
        return !onWater || !current();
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
        if (busy() && !sliding) notes.add(ui.tr("brush_reading"));
        else if (failed) notes.add(ui.tr("brush_failed"));
        else if (current() && fill != null) {
            if (fill.cut()) notes.add(ui.tr("brush_cut"));
            if (late) notes.add(ui.tr("brush_not_loaded"));
            else if (fill.unexplored) notes.add(ui.tr("brush_unexplored"));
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

    /** Beside the title, in the middle of its row. */
    private Rect badge(Rect r) {
        Font font = ui.mc.font;
        int x = r.x() + 8 + font.width(ui.tr("brush_title")) + 6;
        return new Rect(x, r.y() + 7, Skin.badgeWidth(font, ui.tr("brush_experimental")), 13);
    }

    private void badgeTip(GuiGraphicsExtractor g) {
        // Two lines: one would be as wide as a small screen.
        showTip(
                g,
                new Skin.Tip(
                        ui.tr("brush_experimental_tip"),
                        Skin.TITLE,
                        List.of(Skin.Tip.Line.note(ui.tr("brush_experimental_check"), Skin.TEXT))));
    }

    private void sliderTip(GuiGraphicsExtractor g) {
        Font font = ui.mc.font;
        List<Skin.Tip.Line> lines = new ArrayList<>();
        for (String key : new String[] {"brush_tip_less", "brush_tip_more", "brush_tip_top"})
            lines.add(Skin.Tip.Line.note(ui.tr(key), Skin.TEXT));
        showTip(g, new Skin.Tip(ui.tr("brush_reach"), Skin.TITLE, lines));
    }

    private void showTip(GuiGraphicsExtractor g, Skin.Tip tip) {
        Font font = ui.mc.font;
        int wide = tip.width(font);
        int x = Math.min((int) ui.lastMouseX + 12, ui.screen.width - 4 - wide);
        int y = Math.min((int) ui.lastMouseY + 12, ui.screen.height - 4 - tip.height());
        tip.draw(g, font, Math.max(4, x), Math.max(4, y), wide, -2);
    }

    void updateWidgets() {
        brushSave.active = current() && !busy() && ui.hotbar.canSave();
        brushEdit.active = current() && !busy();
    }

    void createBrushWidgets() {
        brushSave = ui.add(
                SkinButton.of(Skin.Kind.PRIMARY, Item.EMERALD, ui.tr("brush_save"), button -> ui.hotbar.quickSave()));
        brushEdit = ui.add(SkinButton.of(Skin.Kind.NORMAL, Item.ROPE, ui.tr("brush_edit"), button -> editPoints()));
    }
}
