package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.SavedAreaStore.Area;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;

/**
 * The PNG export as a viewfinder over the map: the frame of the picture, its size, the choices beside it and the file
 * it writes. It also runs the export and reports its result. The frame can be dragged, which changes the picture
 * only.
 */
final class MapExport extends UiPart {
    private static final int DIM = 0xB808080A, THIRDS = 0x4DFFFFFF, EDGE = 0xFF08080A;
    private static final int PLAIN = 0xFFD2CFC8, FADED = 0xFF77746E, PLATE = 0xD90A0A0C;
    /** The corners: how far outside the frame, their arms and the ticks in the middle of the sides. */
    private static final int OUTSIDE = 6, ARM = 20, TICK = 14, SCREEN_INSET = 12;
    /** A side is grabbed this far inside the frame and outside it; a press that moves less than a jitter is a click. */
    private static final int INSIDE = 4, REACH = 10, JITTER = 3;
    /** Which part of the frame each stroke belongs to, in the order they are drawn. */
    private static final MapGesture.Handle[] STROKES = {
        MapGesture.Handle.NORTH_WEST,
        MapGesture.Handle.NORTH_WEST,
        MapGesture.Handle.NORTH_EAST,
        MapGesture.Handle.NORTH_EAST,
        MapGesture.Handle.SOUTH_WEST,
        MapGesture.Handle.SOUTH_WEST,
        MapGesture.Handle.SOUTH_EAST,
        MapGesture.Handle.SOUTH_EAST,
        MapGesture.Handle.NORTH,
        MapGesture.Handle.SOUTH,
        MapGesture.Handle.WEST,
        MapGesture.Handle.EAST
    };
    /** Xaero's buttons keep the screen's sides. */
    private static final int XAERO_SIDE = 32;
    /** The columns of the choices: the key's cap, the name, then values with their padding and gap. */
    private static final int CAP = 19, NAME = 64, ROW = 22, VALUE_PAD = 5, VALUE_GAP = 3;

    /** The choices beside the frame, each with the key that takes its next value. */
    enum Choice {
        SCALE("M", "shot_scale"),
        TIME("T", "shot_time"),
        AREAS("O", "shot_areas"),
        NAMES("L", "shot_names"),
        FILL("F", "shot_fill"),
        WAYPOINTS("W", "shot_waypoints");
        final String key, label;

        Choice(String key, String label) {
            this.key = key;
            this.label = label;
        }
    }

    /** The window the export returns to. */
    Dialog exportReturn = Dialog.NONE;

    boolean exportRunning;

    ExportPreferences preferences;
    EditBox folder;
    SkinButton time, scale, labels, areas, fill, waypointPins, run, pick, openFolder;
    /** Without a system folder picker the path is typed instead. */
    boolean typing;

    private AreaGeometry target;
    /** The frame is dragged on a selection of its own, so that the map's selection never changes with it. */
    private final SelectionState picture = new SelectionState();
    /** The drag of the frame while the button is held, the picture before it and where it was pressed. */
    private MapGesture.Drag drag;

    private AreaGeometry grabbed;
    private double pressX, pressY;
    private boolean moved;
    /** The viewfinder's own short history of frames; the mod's history knows nothing of the picture. */
    private final Deque<AreaGeometry> earlier = new ArrayDeque<>(), later = new ArrayDeque<>();

    private final MapGesture.Host frameHost = new MapGesture.Host() {
        @Override
        public MapGesture gesture() {
            return drag;
        }

        @Override
        public void clearGesture() {
            drag = null;
        }

        @Override
        public SelectionState state() {
            return picture;
        }

        @Override
        public List<GridPoint> draft() {
            return List.of();
        }

        @Override
        public boolean chunks() {
            return ui.chunks;
        }

        @Override
        public void commit(SelectionState.Snapshot before, String key) {
            if (target == grabbed) return;
            earlier.push(grabbed);
            later.clear();
            if (!(grabbed instanceof RectangleGeometry)) ui.say("shot_rectangle", Hotbar.command());
        }

        @Override
        public void recordDraftChange(List<GridPoint> before) {}

        @Override
        public void selectionMoved() {
            // A frame brought back to where it was keeps the contour it was cut along.
            frameChanged(picture.bounds().equals(grabbed.bounds().blocks()) ? grabbed : picture.geometry());
        }

        @Override
        public void refresh() {}

        @Override
        public void message(String key) {}

        @Override
        public GridPoint snap(MapBridge.Frame frame, double x, double y) {
            return ui.areaSnap.point(frame, x, y);
        }

        @Override
        public boolean shiftDown() {
            return ui.shiftDown;
        }
    };
    /** The file the export writes, named when the viewfinder opened so the path it shows is the one it uses. */
    private String fileName = "";
    /**
     * The viewfinder's scale: the remembered one, lowered until the picture fits; only choosing a scale changes the
     * preference.
     */
    int windowScale = 1;
    /** Minecraft's pixel font from the game's resources; null when they are unavailable. */
    private PixelFont pixelFont;

    /** The sheets of Xaero's waypoint pins and of the skull of a death point; null when unreadable. */
    private BufferedImage pins, skulls;

    /** The packs the font and sheets were read from: a reload brings new ones, as joining a server does. */
    private List<PackResources> fontPacks;

    final Window window = new Window() {
        @Override
        Mode mode() {
            return Mode.ON_MAP;
        }

        @Override
        int width() {
            return 0;
        }

        @Override
        int height() {
            return 0;
        }

        @Override
        String title() {
            return "tool_picture";
        }

        @Override
        Dialog returnTo() {
            return exportReturn;
        }

        @Override
        boolean covers(Rect r, double x, double y) {
            if (drag == null && optionsRect().contains(x, y)) return true;
            for (SkinButton button : new SkinButton[] {run, pick, openFolder})
                if (button.visible && button.isMouseOver(x, y)) return true;
            return typing && folder.isMouseOver(x, y);
        }

        @Override
        void show() {
            ui.show(true, run);
            // They stand by the frame: while it is dragged they would jump about under the pointer.
            ui.show(drag == null, scale, time, areas, labels, fill, waypointPins, pick, openFolder);
            ui.show(typing && drag == null, folder);
        }

        @Override
        void layout(Rect r, int buttonY) {
            arrange();
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderChoices(g);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            for (Choice choice : Choice.values())
                for (int i = 0; i < values(choice).length; i++)
                    if (valueRect(choice, i).contains(event.x(), event.y())) {
                        if (available(choice)) choose(choice, i);
                        return;
                    }
        }

        @Override
        boolean key(KeyEvent event) {
            return exportKey(event);
        }
    };

    MapExport(ExactSelectionController ui) {
        super(ui);
    }

    void exportSelectedArea() {
        Area area = ui.areasWindow.selectedArea();
        if (area != null) exportArea(area, Dialog.AREAS);
    }

    void exportArea(Area area, Dialog returnTo) {
        if (ui.checkedFrame() == null || ui.loadFailed || exportRunning) return;
        ui.areaEdits.flushDraft();
        open(area.geometry(), returnTo);
        // An area picked from the list may lie off the screen; the viewfinder goes to it.
        Rect view = view();
        if (view.x() >= ui.screen.width || view.right() <= 0 || view.y() >= ui.screen.height || view.bottom() <= 0)
            ui.areasWindow.moveMapTo(area);
    }

    /** The picture slot: the selection, or without one the area picked in the list. */
    void exportFromHotbar() {
        if (ui.state.bounds() != null) {
            exportCurrentSelection();
            return;
        }
        Area area = ui.areasWindow.selectedArea();
        if (area == null) ui.say("nothing_to_export");
        else exportArea(area, Dialog.NONE);
    }

    boolean canExportSelection() {
        return ui.enabled()
                && ui.dialog == Dialog.NONE
                && ui.state.phase() == SelectionState.Phase.SELECTED
                && ui.state.geometry() != null
                && !ui.dragging
                && ui.gesture == null
                && ui.polygonTool.draft.isEmpty()
                && !ui.loadFailed
                && !exportRunning;
    }

    private void exportCurrentSelection() {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || !canExportSelection()) return;
        open(ui.state.geometry(), Dialog.NONE);
    }

    private void open(AreaGeometry geometry, Dialog returnTo) {
        cancelDrag();
        earlier.clear();
        later.clear();
        target = geometry;
        fileName = "ExactSelection-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT)) + ".png";
        frameChanged(geometry);
        folder.setValue(preferences.folder);
        typing = false;
        loadFont();
        exportReturn = returnTo;
        ui.dialog = Dialog.EXPORT;
        ui.message = "";
        ui.focus(null);
        makeRoom();
    }

    /**
     * Pans the map when the choices would lie over the frame on either side although the two fit next to each
     * other: a small screen with the frame in its middle.
     */
    private void makeRoom() {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || aside() >= 0) return;
        Rect view = view();
        if (XAERO_SIDE + view.width() + CAP + choicesWidth() > ui.screen.width - 4) return;
        double shift = frame.worldX(view.x()) - frame.worldX(XAERO_SIDE);
        ui.bridge.exactselection$moveCamera(frame.cameraX() + shift, frame.cameraZ(), frame.scale());
    }

    private void loadFont() {
        try {
            var manager = ui.mc.getResourceManager();
            List<PackResources> packs = manager.listPacks().toList();
            if (packs.equals(fontPacks)) return;
            fontPacks = packs;
            pixelFont = null;
            // The game lists a resource's copies from the bottom pack up.
            PixelFont.Resources resources = id -> manager.getResourceStack(Identifier.parse(id)).reversed().stream()
                    .<PixelFont.Source>map(resource -> resource::open)
                    .toList();
            pins = WaypointPainter.read(resources, "xaeroworldmap:gui/gui.png");
            skulls = WaypointPainter.read(resources, "xaerobetterpvp:gui/guis.png");
            pixelFont = PixelFont.load(resources);
        } catch (Exception e) {
            LOG.warn("Minecraft font unavailable; labels use a system font", e);
        }
    }

    /** Xaero's export folder, or the mod's exchange folder before the map has one. */
    Path defaultExportFolder() {
        Path folder = AreaExportService.defaultFolder(ui.bridge.exactselection$processor());
        return folder != null
                ? folder
                : ModFiles.directory(ui.areaStore.root()).resolve("map-exports").toAbsolutePath();
    }

    /** The folder typed or picked (empty: the default one), or null when it is not an absolute path. */
    Path folder() {
        String typed = folder.getValue().trim();
        if (typed.isEmpty()) return defaultExportFolder();
        try {
            Path path = Path.of(typed);
            return path.isAbsolute() ? path.normalize() : null;
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    /** The shape of the picture being framed. */
    AreaGeometry target() {
        return target;
    }

    /** The brightness of the chosen light, given the one the map has now: what the viewfinder and the file show. */
    float brightness(float now) {
        return switch (preferences.time) {
            case NOW -> now;
            case DAY -> 1;
            case NIGHT -> {
                var processor = ui.bridge.exactselection$processor();
                var world = processor == null ? null : processor.getMapWorld();
                var dimension = world == null ? null : world.getCurrentDimension();
                yield dimension == null
                        ? now
                        : processor.getAmbientBrightness(
                                dimension.getDimensionType(processor.getWorldDimensionTypeRegistry()));
            }
        };
    }

    private boolean fits() {
        return target != null && AreaExportService.fits(target.bounds(), windowScale);
    }

    /** Remembers the choices and describes the export, or returns null when the folder is not usable. */
    AreaExportService.Options options() {
        Path chosen = folder();
        MapBridge.Frame frame = ui.checkedFrame();
        var processor = ui.bridge.exactselection$processor();
        if (chosen == null || target == null || frame == null) return null;
        preferences.folder =
                folder.getValue().isBlank() || chosen.equals(defaultExportFolder()) ? "" : chosen.toString();
        preferences.save();
        return new AreaExportService.Options(
                chosen,
                fileName,
                brightness(processor == null ? 1 : processor.getBrightness()),
                windowScale,
                preferences.labels,
                preferences.areas,
                preferences.fill,
                pixelFont,
                frame.scale() / frame.guiScale(),
                preferences.waypoints && ui.waypoints != null
                        ? new WaypointPainter(ui.waypoints.marks(frame.scale()), pins, skulls)
                        : null);
    }

    private void shoot() {
        if (drag != null) drag.finish(frameHost);
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || exportRunning || !fits()) return;
        AreaExportService.Options options = options();
        if (options != null) exportGeometry(frame, target, options);
    }

    private void exportGeometry(MapBridge.Frame frame, AreaGeometry geometry, AreaExportService.Options options) {
        CompletableFuture<AreaExportService.Result> pendingExport;
        try {
            pendingExport = AreaExportService.export(
                    ui.bridge.exactselection$processor(), frame.context(), geometry, ui.areas(), ui.groups(), options);
        } catch (AreaExportService.TooLargeException e) {
            ui.say("area_export_too_large", AreaExportService.MAX_PIXELS);
            return;
        } catch (AreaExportService.UnexploredException e) {
            ui.message = "";
            ui.toasts.show(Item.COMPASS, ui.tr("toast_unexplored"), ui.tr("toast_unexplored_text"), null, null);
            return;
        } catch (Exception e) {
            exportFailed(e);
            return;
        }
        exportRunning = true;
        ui.message = "";
        // The image is composed in the background; the result returns to the client thread for the UI.
        pendingExport.whenComplete((result, failure) -> ui.mc.execute(() -> {
            exportRunning = false;
            if (failure == null) exportCompleted(result);
            else
                exportFailed(
                        failure instanceof CompletionException && failure.getCause() != null
                                ? failure.getCause()
                                : failure);
        }));
    }

    private void exportFailed(Throwable failure) {
        ui.sayError("area_export_failed");
        LOG.error("Could not export selected area", failure);
    }

    private void exportCompleted(AreaExportService.Result result) {
        // The picture is taken: the viewfinder has done its work.
        if (ui.dialog == Dialog.EXPORT) ui.windows.cancelDialog();
        ui.message = "";
        announceFile(
                Item.PAINT,
                ui.tr("toast_picture_saved"),
                Component.literal(result.width() + " × " + result.height()),
                result.file());
    }

    /** Announces a written file, with an offer to show it. */
    void announceFile(Item item, Component title, Path file) {
        Path written = file.toAbsolutePath().normalize();
        announceFile(item, title, Component.literal(written.getFileName().toString()), written);
    }

    private void announceFile(Item item, Component title, Component text, Path file) {
        Path written = file.toAbsolutePath().normalize();
        ui.toasts.show(item, title, text, ui.tr("toast_open"), () -> showFile(written));
    }

    private void showFile(Path file) {
        if (!Files.isRegularFile(file)) {
            ui.say("export_file_missing");
            return;
        }
        Platform.openPath(file.getParent());
    }

    // ---- dragging the frame

    /** Takes the frame as the picture's, at the largest scale up to the remembered one that it fits at. */
    private void frameChanged(AreaGeometry geometry) {
        target = geometry;
        windowScale = preferences.scale;
        while (windowScale > 1 && !AreaExportService.fits(geometry.bounds(), windowScale)) windowScale /= 2;
    }

    /** A left press on the map: on the frame it takes a corner, a side or the whole of it. */
    void grab(double x, double y) {
        // A press while dragging means the release never came.
        cancelDrag();
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || target == null || exportRunning) return;
        Rect shown = shownView(), view = view();
        MapGesture.Handle handle = handleAt(shown, x, y);
        if (handle == null) return;
        // A side pressed to the screen's edge is not where the frame's side is: it goes under the pointer.
        boolean across = handle.x < 0 ? shown.x() == view.x() : shown.right() == view.right();
        boolean down = handle.z < 0 ? shown.y() == view.y() : shown.bottom() == view.bottom();
        picture.set(target.bounds().blocks());
        grabbed = target;
        pressX = x;
        pressY = y;
        moved = false;
        drag = MapGesture.Drag.start(picture.snapshot(), handle, frame, x, y, across, down);
    }

    void follow(MapBridge.Frame frame, double x, double y) {
        if (drag == null) return;
        if (ui.dialog != Dialog.EXPORT || exportRunning) {
            cancelDrag();
            return;
        }
        moved |= Math.hypot(x - pressX, y - pressY) > JITTER;
        if (moved && frame != null) drag.update(frameHost, frame, x, y);
    }

    /** Ends the drag where the button was let go; false when the frame was not held. */
    boolean release(double x, double y) {
        if (drag == null) return false;
        follow(ui.checkedFrame(), x, y);
        if (drag != null) drag.finish(frameHost);
        return true;
    }

    /** The frame goes back to where it was taken from. */
    void cancelDrag() {
        if (drag != null && drag.cancel(frameHost)) frameChanged(grabbed);
    }

    private void step(Deque<AreaGeometry> from, Deque<AreaGeometry> to) {
        if (from.isEmpty() || exportRunning) return;
        to.push(target);
        frameChanged(from.pop());
        ui.message = "";
    }

    /**
     * What a press at this point takes of the frame shown: a corner, a side, all of it from inside, or null beside it.
     */
    static MapGesture.Handle handleAt(Rect r, double x, double y) {
        if (x < r.x() - REACH || x > r.right() + REACH || y < r.y() - REACH || y > r.bottom() + REACH) return null;
        // A small frame keeps a third of itself for moving it.
        int across = sideAt(x, r.x(), r.right(), Math.min(INSIDE, r.width() / 3.0));
        int down = sideAt(y, r.y(), r.bottom(), Math.min(INSIDE, r.height() / 3.0));
        // A corner reaches as far along its sides as its bracket does.
        if (across != 0 && down == 0) down = cornerAt(y, r.y(), r.bottom());
        else if (down != 0 && across == 0) across = cornerAt(x, r.x(), r.right());
        for (MapGesture.Handle handle : MapGesture.Handle.values())
            if (handle.x == across && handle.z == down) return handle;
        return null;
    }

    private static int sideAt(double at, int low, int high, double inside) {
        boolean lower = at <= low + inside, upper = at >= high - inside;
        if (lower && upper) return at < (low + high) / 2.0 ? -1 : 1;
        return lower ? -1 : upper ? 1 : 0;
    }

    private static int cornerAt(double at, int low, int high) {
        double middle = (low + high) / 2.0;
        if (at <= low + ARM - OUTSIDE && at < middle) return -1;
        return at >= high - ARM + OUTSIDE && at >= middle ? 1 : 0;
    }

    /** The part of the frame that is held, or that a press here would take. */
    private MapGesture.Handle lit() {
        if (drag != null) return drag.handle;
        if (exportRunning || !ui.mapFree(ui.lastMouseX, ui.lastMouseY)) return null;
        return handleAt(shownView(), ui.lastMouseX, ui.lastMouseY);
    }

    // ---- the viewfinder

    /** Where the picture's frame stands on screen; it may reach far outside it. */
    private Rect view() {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null || target == null) return new Rect(ui.screen.width / 2, ui.screen.height / 2, 0, 0);
        GeometryBounds b = target.bounds();
        int x = edge(frame.screenX(b.minX()), ui.screen.width);
        int y = edge(frame.screenY(b.minZ()), ui.screen.height);
        return new Rect(
                x,
                y,
                edge(frame.screenX(b.maxX()), ui.screen.width) - x,
                edge(frame.screenY(b.maxZ()), ui.screen.height) - y);
    }

    private static int edge(double value, int screen) {
        return (int) Math.round(Math.max(-screen, Math.min(2.0 * screen, value)));
    }

    /** The frame, pressed to the screen's edges where it is larger than the screen. */
    Rect shownView() {
        Rect view = view();
        int x1 = Math.max(SCREEN_INSET, Math.min(view.x(), ui.screen.width - SCREEN_INSET));
        int y1 = Math.max(SCREEN_INSET, Math.min(view.y(), ui.screen.height - SCREEN_INSET));
        int x2 = Math.max(x1, Math.min(view.right(), ui.screen.width - SCREEN_INSET));
        int y2 = Math.max(y1, Math.min(view.bottom(), ui.screen.height - SCREEN_INSET));
        return new Rect(x1, y1, x2 - x1, y2 - y1);
    }

    /** The picture's thirds; under the area names, which stay readable inside the frame. */
    void renderThirds(GuiGraphicsExtractor g) {
        if (target == null) return;
        Rect view = view();
        int left = Math.max(0, view.x()), top = Math.max(0, view.y());
        int right = Math.min(ui.screen.width, view.right()), bottom = Math.min(ui.screen.height, view.bottom());
        if (left >= right || top >= bottom) return;
        for (int third = 1; third <= 2; third++) {
            int x = view.x() + view.width() * third / 3, y = view.y() + view.height() * third / 3;
            if (x >= left && x < right) g.fill(x, top, x + 1, bottom, THIRDS);
            if (y >= top && y < bottom) g.fill(left, y, right, y + 1, THIRDS);
        }
    }

    /** Darkens the map around the picture and draws its frame and size; under Xaero's own buttons. */
    void renderViewfinder(GuiGraphicsExtractor g, MapBridge.Frame frame) {
        if (target == null) return;
        Rect view = view();
        int width = ui.screen.width, height = ui.screen.height;
        int left = Math.max(0, view.x()), top = Math.max(0, view.y());
        int right = Math.min(width, view.right()), bottom = Math.min(height, view.bottom());
        if (left >= right || top >= bottom) g.fill(0, 0, width, height, DIM);
        else {
            g.fill(0, 0, width, top, DIM);
            g.fill(0, bottom, width, height, DIM);
            g.fill(0, top, left, bottom, DIM);
            g.fill(right, top, width, bottom, DIM);
        }
        if (target instanceof PolygonGeometry polygon) ui.mapOverlays.renderTargetOutline(g, frame, polygon);
        corners(g, shownView());
        renderSize(g);
    }

    private void corners(GuiGraphicsExtractor g, Rect r) {
        int x1 = r.x() - OUTSIDE, y1 = r.y() - OUTSIDE, x2 = r.right() + OUTSIDE, y2 = r.bottom() + OUTSIDE;
        int cx = (r.x() + r.right() - TICK) / 2, cy = (r.y() + r.bottom() - TICK) / 2;
        int[][] strokes = {
            {x1, y1, ARM, 3},
            {x1, y1, 3, ARM},
            {x2 - ARM, y1, ARM, 3},
            {x2 - 3, y1, 3, ARM},
            {x1, y2 - 3, ARM, 3},
            {x1, y2 - ARM, 3, ARM},
            {x2 - ARM, y2 - 3, ARM, 3},
            {x2 - 3, y2 - ARM, 3, ARM},
            {cx, y1, TICK, 3},
            {cx, y2 - 3, TICK, 3},
            {x1, cy, 3, TICK},
            {x2 - 3, cy, 3, TICK}
        };
        // Every dark edge first, so that the two arms of a corner join without a seam.
        for (int[] s : strokes) g.fill(s[0] - 1, s[1] - 1, s[0] + s[2] + 1, s[1] + s[3] + 1, EDGE);
        MapGesture.Handle lit = lit();
        for (int i = 0; i < strokes.length; i++) {
            int[] s = strokes[i];
            // Taking the whole frame lights the four corners, which are the first eight strokes.
            boolean light = lit == STROKES[i] || lit == MapGesture.Handle.MOVE && i < 8;
            g.fill(s[0], s[1], s[0] + s[2], s[1] + s[3], light ? Skin.TITLE : Skin.GOLD);
        }
    }

    /** The picture's size in pixels. */
    Component sizeText() {
        GeometryBounds b = target.bounds();
        return Component.literal(
                shown(Long.toString(b.width() * windowScale)) + " × " + shown(Long.toString(b.length() * windowScale)));
    }

    Rect sizeRect() {
        Rect r = shownView();
        return new Rect(Math.max(XAERO_SIDE, r.x()), Math.max(4, r.y() - 29), ui.mc.font.width(sizeText()) * 2, 18);
    }

    private void renderSize(GuiGraphicsExtractor g) {
        Font font = ui.mc.font;
        Rect at = sizeRect();
        boolean fits = fits();
        g.pose().pushMatrix();
        g.pose().translate(at.x(), at.y());
        g.pose().scale(2, 2);
        g.text(font, sizeText(), 0, 0, fits ? Skin.TITLE : Skin.RED, true);
        g.pose().popMatrix();
        if (!fits)
            g.text(
                    font,
                    ui.tr("export_size_too_large", AreaExportService.MAX_OUTPUT_PIXELS),
                    at.x(),
                    at.y() + 18,
                    Skin.RED,
                    true);
    }

    // ---- the choices beside it

    String[] values(Choice choice) {
        return switch (choice) {
            case SCALE -> new String[] {"1", "2", "4", "8"};
            case TIME ->
                new String[] {
                    ui.tr("shot_now").getString(),
                    ui.tr("shot_day").getString(),
                    ui.tr("shot_night").getString()
                };
            default ->
                new String[] {ui.tr("shot_yes").getString(), ui.tr("shot_no").getString()};
        };
    }

    private int current(Choice choice) {
        return switch (choice) {
            case SCALE -> Integer.numberOfTrailingZeros(windowScale);
            case TIME -> preferences.time.ordinal();
            case AREAS -> preferences.areas ? 0 : 1;
            case NAMES -> preferences.labels ? 0 : 1;
            case FILL -> preferences.fill ? 0 : 1;
            case WAYPOINTS -> preferences.waypoints ? 0 : 1;
        };
    }

    /** Names and fill belong to the areas, waypoints to the Minimap. */
    boolean available(Choice choice) {
        return switch (choice) {
            case NAMES, FILL -> preferences.areas;
            case WAYPOINTS -> ui.waypoints != null;
            default -> true;
        };
    }

    void choose(Choice choice, int index) {
        switch (choice) {
            case SCALE -> windowScale = preferences.scale = ExportPreferences.SCALES[index];
            case TIME -> preferences.time = ExportPreferences.Time.values()[index];
            case AREAS -> preferences.areas = index == 0;
            case NAMES -> preferences.labels = index == 0;
            case FILL -> preferences.fill = index == 0;
            case WAYPOINTS -> preferences.waypoints = index == 0;
        }
        preferences.save();
    }

    private void next(Choice choice) {
        if (available(choice)) choose(choice, (current(choice) + 1) % values(choice).length);
    }

    private int valueWidth(String value) {
        return ui.mc.font.width(value) + 2 * VALUE_PAD;
    }

    private int choicesWidth() {
        int widest = 0;
        for (Choice choice : Choice.values()) {
            int width = -VALUE_GAP;
            for (String value : values(choice)) width += valueWidth(value) + VALUE_GAP;
            widest = Math.max(widest, width);
        }
        return CAP + NAME + widest;
    }

    /**
     * Where the choices start beside the frame: right of it, or left of it when only that side has room; -1 when
     * neither has.
     */
    private int aside() {
        int width = choicesWidth(), right = view().right() + CAP, left = view().x() - CAP - width;
        if (right + width <= ui.screen.width - 4) return Math.max(4, right);
        return left >= XAERO_SIDE ? left : -1;
    }

    /** The rows of choices: beside the frame, else on a plate in the lower right corner. */
    Rect optionsRect() {
        int width = choicesWidth(), height = Choice.values().length * ROW, x = aside();
        // The hotbar and the line of keys keep the bottom of the screen.
        int lowest = Math.max(4, ui.screen.height - 68 - height);
        if (x < 0) return new Rect(ui.screen.width - width - XAERO_SIDE, lowest, width, height);
        return new Rect(x, Math.max(4, Math.min(shownView().y() - 6, lowest)), width, height);
    }

    Rect valueRect(Choice choice, int index) {
        Rect r = optionsRect();
        String[] values = values(choice);
        int x = r.x() + CAP + NAME;
        for (int i = 0; i < index; i++) x += valueWidth(values[i]) + VALUE_GAP;
        return new Rect(x, r.y() + choice.ordinal() * ROW + 3, valueWidth(values[index]), 15);
    }

    /** Where the folder's line and the other folder stand, and the line as far as it fits. */
    private record Lines(int x, int y, int pickX, int pickY, String path) {}

    /**
     * Under the frame, the other folder under the folder's line; with room for one line only, beside it. They keep
     * clear of the choices; a frame that reaches the bottom of the screen has them over its lower edge.
     */
    private Lines folderLines() {
        Font font = ui.mc.font;
        Rect view = shownView(), options = optionsRect(), strip = ui.hotbar.strip, bar = ui.hotbar.bar;
        int floor = strip != null ? strip.y() - 2 : bar != null ? bar.y() - 2 : ui.screen.height - 4;
        int other = Skin.capWidth(font, "D") + 4 + font.width(ui.tr("shot_other_folder"));
        String text = pathText();
        int under = view.bottom() + 12;
        // One line takes 13 and clears the frame's corners from 8 below it, two lines take 29.
        boolean side = under + 29 > floor && view.bottom() + 8 + 13 <= floor;
        int height = side ? 13 : 29;
        int y = Math.max(4, Math.min(under, floor - height));
        boolean beside = y < options.bottom() && y + height > options.y();
        // With the choices left of the frame the lines start after them, else they end before them.
        boolean after = beside && options.right() <= view.x();
        int right = beside && !after ? options.x() - 8 : ui.screen.width - 4;
        int width = side ? font.width(text) + 8 + other : Math.max(font.width(text), other);
        int x = Math.max(after ? options.right() + 8 : XAERO_SIDE, Math.min(view.x(), right - width));
        String shown = tail(text, Math.max(0, right - x - (side ? 8 + other : 0)));
        return side ? new Lines(x, y, x + font.width(shown) + 8, y - 2, shown) : new Lines(x, y, x, y + 16, shown);
    }

    private String pathText() {
        Path chosen = folder();
        if (chosen == null) return ui.tr("export_folder_invalid").getString();
        Path name = chosen.getFileName();
        return (name == null ? chosen.toString() : name.toString()) + " / " + fileName;
    }

    /** The end of a text that fits {@code width}, with an ellipsis in place of what was cut from its start. */
    private String tail(String text, int width) {
        Font font = ui.mc.font;
        if (font.width(text) <= width) return text;
        return "…" + font.plainSubstrByWidth(text, Math.max(0, width - font.width("…")), true);
    }

    private void arrange() {
        Rect options = optionsRect();
        SkinButton[] names = {scale, time, areas, labels, fill, waypointPins};
        for (Choice choice : Choice.values()) {
            SkinButton button = names[choice.ordinal()];
            place(button, options.x(), options.y() + choice.ordinal() * ROW + 3, CAP + NAME - 3, 15);
            button.active = available(choice);
        }
        // Over the words that name its key; without the strip of keys, over the picture's size.
        Rect size = sizeRect(), hint = ui.hotbar.hintRect("Enter");
        Rect shoot = hint != null ? hint : size;
        place(run, shoot.x(), shoot.y(), shoot.width(), shoot.height());
        run.active = !exportRunning && folder() != null && fits();
        Lines lines = folderLines();
        place(openFolder, lines.x(), lines.y() - 2, Math.max(1, ui.mc.font.width(lines.path())), 12);
        Path chosen = folder();
        openFolder.active = chosen != null && Files.isDirectory(chosen);
        int other = Skin.capWidth(ui.mc.font, "D") + 4 + ui.mc.font.width(ui.tr("shot_other_folder"));
        place(pick, lines.pickX(), lines.pickY(), other, 13);
        place(
                folder,
                lines.x(),
                lines.y() + (lines.pickY() < lines.y() ? -20 : 32),
                Math.min(280, ui.screen.width - lines.x() - 4),
                18);
        // The default folder stays greyed in the empty field.
        folder.setHint(Component.literal(tail(defaultExportFolder().toString(), folder.getWidth() - 8)));
    }

    private void renderChoices(GuiGraphicsExtractor g) {
        if (target == null || drag != null) return;
        Font font = ui.mc.font;
        Rect r = optionsRect();
        if (aside() < 0) g.fill(r.x() - 4, r.y() - 2, r.right() + 4, r.bottom() + 2, PLATE);
        for (Choice choice : Choice.values()) {
            int y = r.y() + choice.ordinal() * ROW;
            boolean available = available(choice);
            Skin.cap(g, font, choice.key, r.x(), y + 4);
            g.text(
                    font,
                    Skin.fit(font, ui.tr(choice.label).getString(), NAME - 4),
                    r.x() + CAP,
                    y + 7,
                    available ? Skin.TEXT : FADED,
                    true);
            String[] values = values(choice);
            for (int i = 0; i < values.length; i++) {
                Rect value = valueRect(choice, i);
                boolean chosen = i == current(choice);
                if (chosen && available) {
                    g.fill(value.x(), value.y(), value.right(), value.bottom(), Skin.GOLD);
                    g.fill(value.x() + 1, value.y() + 1, value.right() - 1, value.bottom() - 1, Skin.CHOSEN);
                } else if (available && value.contains(ui.lastMouseX, ui.lastMouseY))
                    g.fill(value.x(), value.y(), value.right(), value.bottom(), 0x30FFFFFF);
                int color = !available ? FADED : chosen ? Skin.CHOSEN_TEXT : PLAIN;
                g.text(font, values[i], value.x() + VALUE_PAD, value.y() + 4, color, true);
            }
        }
        Lines lines = folderLines();
        int x = lines.x(), y = lines.y();
        g.text(font, lines.path(), x, y, folder() == null ? Skin.RED : PLAIN, true);
        Skin.cap(g, font, "D", lines.pickX(), lines.pickY());
        g.text(
                font,
                ui.tr("shot_other_folder"),
                lines.pickX() + Skin.capWidth(font, "D") + 4,
                lines.pickY() + 3,
                PLAIN,
                true);
    }

    private boolean exportKey(KeyEvent event) {
        if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
            shoot();
            return true;
        }
        // Esc lets go of a held frame first and leaves the viewfinder open.
        if (event.key() == InputConstants.KEY_ESCAPE && drag != null) {
            cancelDrag();
            return true;
        }
        boolean editing = ui.screen.getFocused() instanceof EditBox field && ui.widgets.contains(field);
        if (editing) return false;
        if ((event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) {
            boolean shift = (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
            if (event.key() != InputConstants.KEY_Z && event.key() != InputConstants.KEY_Y) return false;
            if (drag != null) cancelDrag();
            else if (event.key() == InputConstants.KEY_Y || shift) step(later, earlier);
            else step(earlier, later);
            return true;
        }
        Choice choice = switch (event.key()) {
            case InputConstants.KEY_M -> Choice.SCALE;
            case InputConstants.KEY_T -> Choice.TIME;
            case InputConstants.KEY_O -> Choice.AREAS;
            case InputConstants.KEY_L -> Choice.NAMES;
            case InputConstants.KEY_F -> Choice.FILL;
            case InputConstants.KEY_W -> Choice.WAYPOINTS;
            default -> null;
        };
        if (choice != null) next(choice);
        else if (event.key() == InputConstants.KEY_D) pickFolder();
        else if (event.key() == InputConstants.KEY_E) openChosenFolder();
        else return false;
        return true;
    }

    private void openChosenFolder() {
        Path chosen = folder();
        if (chosen != null && Files.isDirectory(chosen)) Platform.openPath(chosen);
    }

    /** The system folder picker; a chosen folder goes into the folder field, which shows without a picker. */
    private void pickFolder() {
        Platform.pickFolder(
                ui.tr("export_pick_title").getString(),
                folder(),
                // The field is read when the answer comes: the screen may have been rebuilt in the meantime.
                chosen -> folder.setValue(chosen),
                () -> {
                    ui.message = ui.tr("export_pick_unavailable").getString();
                    typing = true;
                    folder.visible = true;
                    ui.focus(folder);
                });
    }

    void createExportWidgets() {
        // The screen was rebuilt: its size changed under a held frame.
        cancelDrag();
        String typed = folder == null ? preferences.folder : folder.getValue();
        folder = new SkinField(ui.mc.font, Component.empty());
        folder.setMaxLength(1024);
        folder.setValue(typed);
        ui.widgets.add(folder);
        scale = plain("shot_scale", "export_scale_tooltip", () -> next(Choice.SCALE));
        time = plain("shot_time", "export_time_tooltip", () -> next(Choice.TIME));
        areas = plain("shot_areas", "export_areas_tooltip", () -> next(Choice.AREAS));
        labels = plain("shot_names", "export_labels_tooltip", () -> next(Choice.NAMES));
        fill = plain("shot_fill", "export_fill_tooltip", () -> next(Choice.FILL));
        waypointPins = plain("shot_waypoints", "export_waypoints_tooltip", () -> next(Choice.WAYPOINTS));
        run = plain("hint_shoot", "hint_shoot", this::shoot);
        openFolder = plain("hint_open_folder", "hint_open_folder", this::openChosenFolder);
        pick = plain("shot_other_folder", "export_pick_tooltip", this::pickFolder);
    }

    /** A button that draws nothing: it lies over words the viewfinder writes itself. */
    private SkinButton plain(String key, String tooltip, Runnable action) {
        SkinButton button = ui.add(new SkinButton(SkinButton.Look.PLAIN, null, ui.tr(key), pressed -> action.run()));
        ui.tip(button, ui.tr(tooltip));
        return button;
    }
}
