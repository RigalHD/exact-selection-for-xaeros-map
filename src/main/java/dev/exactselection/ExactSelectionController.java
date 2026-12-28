package dev.exactselection;

import static dev.exactselection.ModLog.LOG;

import dev.exactselection.MapOverlays.MapLabel;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import xaero.map.gui.GuiMap;

/**
 * The map tool on one World Map screen: owns the selection, its history and the state the {@link UiPart jobs} share,
 * receives Xaero's input and render calls and passes each to the job it belongs to.
 */
public final class ExactSelectionController {
    final RulerTool rulerTool = new RulerTool(this);
    final PolygonTool polygonTool = new PolygonTool(this);
    final MapOverlays mapOverlays = new MapOverlays(this);
    final WaypointsWindow waypointsWindow = new WaypointsWindow(this);
    final GroupsWindow groupsWindow = new GroupsWindow(this);
    final AreasWindow areasWindow = new AreasWindow(this);
    final TransferWindow transferWindow = new TransferWindow(this);
    final SettingsWindow settingsWindow = new SettingsWindow(this);
    final SearchWindow searchWindow = new SearchWindow(this);
    final MapExport mapExport = new MapExport(this);
    final Hotbar hotbar = new Hotbar(this);
    final SelectionTip selectionTip = new SelectionTip(this);
    final Toasts toasts = new Toasts(this);
    final Dropdown dropdown = new Dropdown(this);
    final ColorPick colorPick = new ColorPick(this);
    final MapPointer mapPointer = new MapPointer(this);
    final ExactNumbers exactNumbers = new ExactNumbers(this);
    final ActionMenu actionMenu = new ActionMenu(this);
    final BrushTool brushTool = new BrushTool(this);
    final Tutorial tutorial = new Tutorial(this);
    final AreaSnap areaSnap = new AreaSnap(this);
    final AreaEdits areaEdits = new AreaEdits(this);
    final NewAreaWindow newAreaWindow = new NewAreaWindow(this);
    final Windows windows = new Windows(this);
    final InputRouter input = new InputRouter(this);

    /** The text fields of the windows; a field keeps what was typed when Xaero rebuilds the screen. */
    enum DialogField {
        WIDTH(10),
        LENGTH(10),
        /** The corners in the exact numbers: "x, z". */
        CORNER_A(32),
        CORNER_B(32),
        /** The name of the area checked in the Areas window. */
        AREA_NAME(128),
        GROUP_NAME(128),
        POINT_SEARCH(128),
        /** The name of the area or route being saved. */
        NEW_AREA(128),
        /** The new name of the checked waypoints. */
        RENAME(128),
        /** A color as #RRGGBB, in the color window and in the window of a new area. */
        HEX(7);

        final int maxLength;

        DialogField(int maxLength) {
            this.maxLength = maxLength;
        }
    }

    enum Dialog {
        NONE,
        /** Exact numbers over the map. */
        EXACT,
        AREAS,
        /** The window of one group. */
        GROUP,
        AREA_NAME,
        WAYPOINTS,
        IMPORT,
        EXPORT,
        SETTINGS,
        SEARCH,
        /** The magic brush. */
        BRUSH
    }
    /**
     * Xaero builds a new screen for every map opening; the tool outlives them, so its selection and history survive.
     */
    private static ExactSelectionController current;

    GuiMap screen;
    MapBridge bridge;
    /** A new map screen has no frame until it first renders, which must not count as a lost map. */
    private boolean awaitingFrame;
    /** The stored areas must be read again on the next frame. */
    private boolean areasStale;

    final Minecraft mc;
    final SelectionState state = new SelectionState();
    final SelectionHistory history = new SelectionHistory();
    final WaypointAccess waypoints;
    final SavedAreaStore areaStore;
    final UiState uiState;
    final List<AbstractWidget> widgets = new ArrayList<>();

    /** One field for each {@link DialogField}, in its order. */
    final EditBox[] dialogFields = new EditBox[DialogField.values().length];

    SkinButton modalApply;

    Button modalCancel;
    ModSettings autosave;
    /** A press whose pointer moves less than this many GUI pixels is a click, not a move or resize. */
    static final double CLICK_SLOP = 3;

    MapBridge.Context context;
    WaypointAccess.Snapshot selected;
    boolean syncing, dragging, chunks, loadFailed;
    double lastMouseX, lastMouseY;
    /** Whether the left button is held after a press on the open window, which then follows the pointer. */
    boolean windowPressed;

    Dialog dialog = Dialog.NONE;
    /**
     * The map gesture in progress, or null. It ends through its finish or cancel; disable, reset and changes that
     * replace the selection drop it outright, which turns a later finish or cancel of it into a no-op.
     */
    MapGesture gesture;

    final MapGesture.Host gestureHost = new MapGesture.Host() {
        @Override
        public MapGesture gesture() {
            return gesture;
        }

        @Override
        public void clearGesture() {
            gesture = null;
        }

        @Override
        public SelectionState state() {
            return state;
        }

        @Override
        public List<GridPoint> draft() {
            return polygonTool.draft;
        }

        @Override
        public boolean chunks() {
            return chunks;
        }

        @Override
        public void commit(SelectionState.Snapshot before, String key) {
            commitSelection(before, state.snapshot(), key);
        }

        @Override
        public void recordDraftChange(List<GridPoint> before) {
            polygonTool.recordDraftChange(before);
        }

        @Override
        public void selectionMoved() {
            updateSelection();
        }

        @Override
        public void refresh() {
            refreshSelectionState();
        }

        @Override
        public void message(String key) {
            say(key);
        }

        @Override
        public GridPoint snap(MapBridge.Frame frame, double x, double y) {
            return areaSnap.point(frame, x, y);
        }

        @Override
        public boolean shiftDown() {
            return shiftDown;
        }
    };
    private MapBridge.Context historyContext;
    String message = "";
    /** The message that reports a failure, shown in red while it is the current one. */
    String errorMessage = "";

    boolean shiftDown, altDown;

    public ExactSelectionController(GuiMap screen, MapBridge bridge) {
        this(
                screen,
                bridge,
                Minecraft.getInstance(),
                new SavedAreaStore(FabricLoader.getInstance().getConfigDir()),
                FabricLoader.getInstance().isModLoaded("xaerominimap")
                        ? SafeWaypointAccess.create(XaeroWaypointBridge::new)
                        : null,
                UiState.load(FabricLoader.getInstance().getConfigDir()));
    }

    /** Leaving a world: the next map gets a new tool, and this one lets go of the world it showed. */
    public static void forget() {
        current = null;
    }

    ExactSelectionController(
            GuiMap screen, MapBridge bridge, Minecraft mc, SavedAreaStore areaStore, WaypointAccess waypoints) {
        this(screen, bridge, mc, areaStore, waypoints, UiState.inMemory());
    }

    ExactSelectionController(
            GuiMap screen,
            MapBridge bridge,
            Minecraft mc,
            SavedAreaStore areaStore,
            WaypointAccess waypoints,
            UiState uiState) {
        this.uiState = uiState;
        chunks = uiState.chunks;
        newAreaWindow.newAreaColor = uiState.newAreaColor;
        newAreaWindow.newAreaOpacity = uiState.newAreaOpacity;
        this.screen = screen;
        this.bridge = bridge;
        this.mc = mc;
        this.areaStore = areaStore;
        this.waypoints = waypoints;
        this.autosave = ModSettings.load(areaStore.root());
        mapExport.preferences = ExportPreferences.load(areaStore.root());
    }

    public static ExactSelectionController forScreen(GuiMap screen, MapBridge bridge) {
        if (current == null) current = new ExactSelectionController(screen, bridge);
        else current.useScreen(screen, bridge);
        return current;
    }

    private void useScreen(GuiMap screen, MapBridge bridge) {
        this.screen = screen;
        this.bridge = bridge;
        awaitingFrame = true;
        // Mod Menu's settings and the area file may have changed while the map was closed.
        autosave = ModSettings.load(areaStore.root());
        areaStore.reload();
        areasStale = true;
    }

    /** The map screen is going away: what is held or open ends, the selection and its history stay. */
    public void suspend() {
        if (holding()) cancelGesture();
        mapExport.cancelDrag();
        dragging = false;
        actionMenu.close();
        rulerTool.endPress();
        if (dialog == Dialog.AREAS || dialog == Dialog.GROUP) areaEdits.flushDraft();
        dropdown.close();
        windowPressed = false;
        selectionTip.pressed = false;
        windows.dropTitle();
        waypointsWindow.dropPending();
        dialog = Dialog.NONE;
    }

    Component tr(String key, Object... args) {
        return Component.translatable("exactselection." + key, args);
    }

    /**
     * "1 chunk", "5 chunks", "2 чанка": {@code shown}, the written {@code count}, in the key that the language's
     * grammar picks for it.
     */
    Component counted(long count, String shown, String one, String few, String many) {
        boolean slavic = tr("plural_rule").getString().equals("slavic");
        return tr(plural(count, slavic, one, few, many), shown);
    }

    /** By the Slavic rule 21 takes the form of 1 and 22 that of 2; by the other only 1 does. */
    static String plural(long count, boolean slavic, String one, String few, String many) {
        long n = Math.abs(count), last = n % 10, two = n % 100;
        if (slavic ? last == 1 && two != 11 : n == 1) return one;
        return slavic && last >= 2 && last <= 4 && (two < 10 || two >= 20) ? few : many;
    }

    Component chunkCount(long chunks) {
        return counted(chunks, Long.toString(chunks), "chunks_one", "chunks_few", "chunks_many");
    }

    /** The message the window or toast shows next. */
    void say(String key, Object... args) {
        message = tr(key, args).getString();
    }

    /** A message about something that failed. */
    void sayError(String key, Object... args) {
        say(key, args);
        errorMessage = message;
    }

    /** Whether the pointer is over the hotbar, the strip, the tooltip or a message, which keep it from the map. */
    boolean overInterface(double x, double y) {
        return enabled() && (hotbar.over(x, y) || selectionTip.over(x, y)) || toasts.over(x, y) || tutorial.over(x, y);
    }

    List<Area> areas() {
        return areaStore.state().areas();
    }

    /** Why the saved areas are unavailable: a damaged file, or one a newer version of the mod wrote. */
    String loadFailedKey() {
        return areaStore.newerFile() ? "area_file_newer" : "area_load_failed";
    }

    /** After the stored areas changed: a selection whose saved area no longer exists stops editing it. */
    void detachMissingSource() {
        if (state.source() != null && areasWindow.area(state.source()) == null) state.detach();
    }

    List<Group> groups() {
        return areaStore.state().groups();
    }

    public void init() {
        // Xaero rebuilds its widgets on resize and when changing dimensions/settings.
        String[] dialogDraft = dialogFields[0] == null
                ? null
                : Arrays.stream(dialogFields).map(EditBox::getValue).toArray(String[]::new);
        widgets.clear();
        tooltips.clear();
        hotbar.createWidgets();
        windows.createWindowWidgets();
        areasWindow.createAreaWidgets();
        newAreaWindow.createNewAreaWidgets();
        groupsWindow.createGroupWidgets();
        areasWindow.createTabWidgets();
        transferWindow.createTransferWidgets();
        waypointsWindow.createWaypointWidgets();
        actionMenu.createMenuWidgets();
        brushTool.createBrushWidgets();
        tutorial.createButtons();
        mapExport.createExportWidgets();
        settingsWindow.createSettingsWidgets();
        searchWindow.createSearchWidgets();
        exactNumbers.createWidgets();
        for (AbstractWidget widget : widgets) screen.addWidget(widget);
        if (dialogDraft != null) {
            for (DialogField field : DialogField.values()) setDialogValue(field, dialogDraft[field.ordinal()]);
        }
        updateVisibility();
    }

    /** The position and size of every button come from its window's layout. */
    private SkinButton addButton(Component label, String tooltipKey, Runnable action) {
        SkinButton result = new SkinButton(SkinButton.Look.BUTTON, null, label, button -> action.run());
        if (tooltipKey != null) result.setTooltip(Tooltip.create(tr(tooltipKey)));
        widgets.add(result);
        return result;
    }

    /** The last tooltip text of each widget; cleared with the widgets. */
    private final java.util.Map<AbstractWidget, String> tooltips = new java.util.HashMap<>();

    /** Sets a tooltip that follows the state; called every frame, it makes a new one only when the text changed. */
    void tip(AbstractWidget widget, Component text) {
        if (text == null) {
            if (tooltips.remove(widget) != null) widget.setTooltip(null);
            return;
        }
        String shown = text.getString();
        if (shown.equals(tooltips.put(widget, shown))) return;
        widget.setTooltip(Tooltip.create(text));
    }

    SkinButton button(String key, Runnable action) {
        return addButton(tr(key), null, action);
    }

    SkinButton button(String key, String tooltipKey, Runnable action) {
        return addButton(tr(key), tooltipKey, action);
    }

    EditBox field(DialogField field) {
        return dialogFields[field.ordinal()];
    }

    /** Fills a field from the program, which is not the user typing: its responder stays quiet. */
    void setDialogValue(DialogField field, String value) {
        syncing = true;
        field(field).setValue(value);
        syncing = false;
    }

    static void place(AbstractWidget widget, int x, int y, int width, int height) {
        widget.setX(x);
        widget.setY(y);
        widget.setWidth(Math.max(1, width));
        widget.setHeight(height);
    }

    public boolean enabled() {
        return state.enabled();
    }

    /** Whether the map must not zoom: a window waits in the middle, or the pointer is over a window. */
    public boolean confirmationOpen() {
        return dialog != Dialog.NONE && !mapFree(lastMouseX, lastMouseY);
    }

    /** Whether the pointer is on the map itself: no window covers it or makes it wait. */
    boolean mapFree(double x, double y) {
        if (dropdown.isOpen()) return false;
        Rect popup = colorPick.popup();
        if (popup != null && popup.contains(x, y)) return false;
        return dialog == Dialog.NONE || !windows.modal() && !windows.covers(x, y) && !overInterface(x, y);
    }

    <T extends AbstractWidget> T add(T widget) {
        widgets.add(widget);
        return widget;
    }

    public boolean coordinateFieldFocused() {
        return screen.getFocused() instanceof EditBox field && widgets.contains(field);
    }

    void toggle() {
        if (enabled()) {
            disable();
            return;
        }
        MapBridge.Frame frame = bridge.exactselection$frame();
        if (frame == null) return;
        bridge.exactselection$clearNativeInput();
        screen.clearFocus();
        state.enable();
        context = frame.context();
        message = "";
    }

    /** Cancels the current gesture and resyncs the panel; false when there was none. */
    boolean cancelGesture() {
        MapGesture current = gesture;
        if (current == null || !current.cancel(gestureHost)) return false;
        refreshSelectionState();
        return true;
    }

    boolean holding() {
        return gesture instanceof MapGesture.Held;
    }

    /** A change made while a two-click selection is open is recorded from before its first click. */
    SelectionState.Snapshot historyBase() {
        return state.phase() == SelectionState.Phase.PREVIEW && gesture instanceof MapGesture.Corners corners
                ? corners.before
                : state.snapshot();
    }

    // A preview restored from history has no gesture; its first corner lies in the same chunk as the origin.
    int chunkOriginX() {
        return gesture instanceof MapGesture.Corners corners
                ? corners.originX
                : state.bounds().x1();
    }

    int chunkOriginZ() {
        return gesture instanceof MapGesture.Corners corners
                ? corners.originZ
                : state.bounds().z1();
    }

    public void disable() {
        if (enabled()) bridge.exactselection$clearNativeInput();
        if (state.bounds() != null) {
            var before = historyBase();
            state.disable();
            // Undo brings the selection back into the reopened tool; redo only clears it again, leaving the tool on.
            history.recordApplied(
                    selectionAction(before, new SelectionState.Snapshot(SelectionState.Phase.READY, null), "clear"));
        } else state.disable();
        selected = null;
        waypointsWindow.dropPending();
        context = null;
        dragging = false;
        gesture = null;
        polygonTool.discardDraft();
        polygonTool.turnOff();
        rulerTool.setRulerMode(false);
        dialog = Dialog.NONE;
        message = "";
        focus(null);
    }

    void reset() {
        var before = historyBase();
        state.reset();
        if (!before.equals(state.snapshot())) history.recordApplied(selectionAction(before, state.snapshot(), "clear"));
        selected = null;
        waypointsWindow.dropPending();
        polygonTool.discardDraft();
        gesture = null;
        dragging = false;
        message = "";
        focus(null);
    }

    MapBridge.Frame checkedFrame() {
        MapBridge.Frame frame = bridge.exactselection$frame();
        if (frame != null) awaitingFrame = false;
        if (enabled() && !awaitingFrame && (frame == null || !Objects.equals(context, frame.context()))) disable();
        if (frame != null && !Objects.equals(historyContext, frame.context())) {
            history.clear();
            historyContext = frame.context();
            areasWindow.forgetAreas();
            searchWindow.forgetRecent();
            groupsWindow.forgetGroups();
            brushTool.reset();
            areasStale = true;
        }
        if (frame != null && areasStale) {
            areasStale = false;
            try {
                areaStore.useContext(frame.context());
                loadFailed = areaStore.loadFailed();
            } catch (Exception e) {
                loadFailed = true;
                sayError(loadFailedKey());
                LOG.error("Could not load saved areas", e);
            }
        }
        return frame;
    }

    private SelectionHistory.Action selectionAction(
            SelectionState.Snapshot before, SelectionState.Snapshot after, String key) {
        return new SelectionHistory.Action() {
            @Override
            public void undo() {
                state.restore(before);
                refreshSelectionState();
            }

            @Override
            public void redo() {
                state.restore(after);
                refreshSelectionState();
            }

            @Override
            public String label() {
                return tr("history_" + key).getString();
            }
        };
    }

    private void refreshSelectionState() {
        // History may have replaced the preview a two-click selection was waiting on.
        if (holding() || state.phase() != SelectionState.Phase.PREVIEW) gesture = null;
        dragging = false;
        updateSelection();
    }

    void commitSelection(SelectionState.Snapshot before, SelectionState.Snapshot after, String key) {
        if (!before.equals(after)) {
            SelectionHistory.Action action = selectionAction(before, after, key);
            Area edited = areasWindow.editedArea();
            if (autosave.covers(ModSettings.Field.GEOMETRY)
                    && edited != null
                    && !loadFailed
                    && after.phase() == SelectionState.Phase.SELECTED
                    && after.geometry() != null
                    && Objects.equals(after.source(), edited.id())
                    && !edited.geometry().equals(after.geometry()))
                action = areaEdits.withGeometryAutosave(action, edited, after.geometry());
            history.recordApplied(action);
            // A new change ends redoing an undone contour, which would otherwise keep blocking undo.
            if (polygonTool.draft.isEmpty()) polygonTool.draftRedo.clear();
        }
        refreshSelectionState();
    }

    void undo() {
        if (dialog == Dialog.NONE && gesture instanceof MapGesture.VertexDrag) {
            cancelGesture();
            say("draft_cancelled");
            return;
        }
        if (dialog == Dialog.NONE && polygonTool.mode && polygonTool.undoDraft()) return;
        if (dialog == Dialog.NONE && gesture instanceof MapGesture.Drag) {
            cancelGesture();
            say("draft_cancelled");
            return;
        }
        if (dialog == Dialog.NONE
                && gesture instanceof MapGesture.Corners
                && state.phase() == SelectionState.Phase.PREVIEW) {
            cancelGesture();
            say("draft_cancelled");
            return;
        }
        undoStored();
    }

    /** Takes back the latest finished step, leaving whatever is being drawn as it is. */
    void undoStored() {
        if (!history.canUndo()) return;
        try {
            history.undo();
            say("history_undone");
        } catch (Exception e) {
            sayError("history_failed");
            LOG.error("Could not undo a step", e);
        }
        refreshSelectionState();
    }

    void redo() {
        if (dialog == Dialog.NONE && polygonTool.mode && !holding() && polygonTool.redoDraft()) return;
        if (!history.canRedo() || dialog == Dialog.NONE && (!polygonTool.draft.isEmpty() || gesture != null)) return;
        try {
            history.redo();
            say("history_redone");
        } catch (Exception e) {
            sayError("history_failed");
            LOG.error("Could not redo a step", e);
        }
        refreshSelectionState();
    }

    void toggleChunks() {
        chunks = !chunks;
        uiState.chunks = chunks;
        uiState.save();
        say(chunks ? "units_now_chunks" : "units_now_blocks");
        if (chunks && state.phase() == SelectionState.Phase.PREVIEW && gesture instanceof MapGesture.Corners corners) {
            corners.cancel(gestureHost);
        }
        // A saved area being edited keeps its shape until the user changes it; only new edits snap.
        if (state.phase() == SelectionState.Phase.SELECTED
                && state.bounds() != null
                && chunks
                && areasWindow.editedArea() == null) {
            try {
                SelectionBounds next = state.bounds().expandedToChunks();
                if (!next.equals(state.bounds())) setSelection(next, "snap_chunks");
            } catch (IllegalArgumentException e) {
                chunks = false;
                uiState.chunks = false;
                uiState.save();
                sayError("invalid_coordinates");
            }
        }
    }

    void setSelection(SelectionBounds bounds, String key) {
        var before = historyBase();
        state.set(bounds);
        gesture = null;
        commitSelection(before, state.snapshot(), key);
    }

    MapGesture.Handle hitHandle(MapBridge.Frame frame, double x, double y) {
        SelectionBounds b = state.bounds();
        if (b == null || state.phase() != SelectionState.Phase.SELECTED || state.geometry() instanceof PolygonGeometry)
            return null;
        return MapGesture.Drag.handleAt(frame, b, x, y);
    }

    boolean insideBounds(MapBridge.Frame frame, double x, double y) {
        AreaGeometry geometry = state.geometry();
        if (geometry == null || state.phase() != SelectionState.Phase.SELECTED) return false;
        return geometry.containsPoint(frame.worldX(x), frame.worldZ(y));
    }

    public void beforeRender(int renderMouseX, int renderMouseY) {
        double mouseX = pointerX(renderMouseX), mouseY = pointerY(renderMouseY);
        if (!enabled()) {
            toasts.tick(mouseX, mouseY);
            return;
        }
        if (waypointsWindow.scrollbarDragging) {
            if (dialog == Dialog.WAYPOINTS) waypointsWindow.dragWaypointScrollbar(mouseY);
            else waypointsWindow.endScrollbarDrag();
        }

        MapBridge.Frame frame = checkedFrame();
        toasts.tick(mouseX, mouseY);
        selectionTip.drag(mouseX, mouseY);
        if (windowPressed) {
            colorPick.drag(mouseX, mouseY);
            if (!windows.dragTitle(mouseX, mouseY) && dialog != Dialog.NONE)
                windows.window().drag(mouseX, mouseY);
        }
        if (dialog == Dialog.BRUSH) brushTool.tick();
        if (frame != null && dragging && waypointsWindow.pending == null && !windows.modal())
            bridge.exactselection$pan(mouseX - lastMouseX, mouseY - lastMouseY);
        if (frame != null && !windows.modal()) hotbar.expireMessage();
        mapPointer.followPointer(frame, mouseX, mouseY);
        if (frame != null) {
            polygonTool.trackPolygonCursor(frame, mouseX, mouseY);
            rulerTool.trackRulerCursor(frame, mouseX, mouseY);
        }
        // Only the second corner of a selection follows the pointer.
        if (frame != null
                && state.phase() == SelectionState.Phase.PREVIEW
                && dialog == Dialog.NONE
                && !rulerTool.mode
                && !overInterface(mouseX, mouseY)
                && !overNativeWidget(mouseX, mouseY)) {
            try {
                AreaSnap.Block corner = areaSnap.block(frame, mouseX, mouseY);
                int wx = corner.x(), wz = corner.z();
                if (chunks) {
                    int originX = chunkOriginX(), originZ = chunkOriginZ();
                    int ax = ChunkSelection.anchor(originX, wx), az = ChunkSelection.anchor(originZ, wz);
                    int ex = ChunkSelection.endpoint(wx, originX), ez = ChunkSelection.endpoint(wz, originZ);
                    state.hover(ax, az, ex, ez);
                } else state.hover(wx, wz);
            } catch (IllegalArgumentException ignored) {
                /* Cursor outside world bounds. */
            }
        }
        lastMouseX = mouseX;
        lastMouseY = mouseY;
    }

    // Render callbacks get whole GUI pixels while clicks carry the fractional cursor. At high zoom one GUI pixel
    // spans several screen pixels, so previews must use the click precision to land on the same block.
    private double pointerX(int renderMouseX) {
        if (mc.mouseHandler == null || mc.getWindow() == null) return renderMouseX;
        double exact = mc.mouseHandler.getScaledXPos(mc.getWindow());
        return Math.abs(exact - renderMouseX) < 1 ? exact : renderMouseX;
    }

    private double pointerY(int renderMouseY) {
        if (mc.mouseHandler == null || mc.getWindow() == null) return renderMouseY;
        double exact = mc.mouseHandler.getScaledYPos(mc.getWindow());
        return Math.abs(exact - renderMouseY) < 1 ? exact : renderMouseY;
    }

    /** The shape the waypoints were last counted for, and when. */
    private AreaGeometry countedFor;

    private long countedAt;

    /**
     * Every frame: the waypoints in the selection are counted again when its shape changed, or a few times a second.
     */
    private void followWaypoints() {
        if (state.geometry() != countedFor || Util.getMillis() - countedAt >= 250) updateSelection();
    }

    void updateSelection() {
        countedFor = state.geometry();
        countedAt = Util.getMillis();
        selected = waypoints == null || !polygonTool.draft.isEmpty() || state.phase() != SelectionState.Phase.SELECTED
                ? null
                : waypoints.select(context, state.geometry());
    }

    /** An error while drawing must not reach Xaero's own rendering, where it would close the game. */
    private boolean drawErrorLogged;

    private void drawFailed(RuntimeException error) {
        if (drawErrorLogged) return;
        drawErrorLogged = true;
        LOG.error("Could not draw the selection tool; this frame is skipped", error);
    }

    private static boolean hidesWaypoints;

    /** Whether Xaero leaves its waypoints off the map, as the file under the viewfinder will. */
    public static boolean hidesWaypoints() {
        return hidesWaypoints;
    }

    /**
     * The brightness Xaero draws the map with: its own, except under the viewfinder. Asked once a frame, before the
     * map draws its elements.
     */
    public float mapBrightness(float now) {
        hidesWaypoints = dialog == Dialog.EXPORT && !mapExport.preferences.waypoints;
        return dialog == Dialog.EXPORT ? mapExport.brightness(now) : now;
    }

    public void renderMapOverlays(GuiGraphicsExtractor g, int renderMouseX, int renderMouseY) {
        try {
            drawMapOverlays(g, renderMouseX, renderMouseY);
        } catch (RuntimeException error) {
            drawFailed(error);
        }
    }

    private void drawMapOverlays(GuiGraphicsExtractor g, int renderMouseX, int renderMouseY) {
        double mouseX = pointerX(renderMouseX), mouseY = pointerY(renderMouseY);
        MapBridge.Frame frame = checkedFrame();
        if (frame == null || !enabled() && (!areaStore.state().showOnMap() || areas().isEmpty())) return;
        List<MapLabel> mapLabels = new ArrayList<>();
        g.nextStratum();
        if (enabled()) {
            followWaypoints();
            // With the tool on, saved areas always show: the Map switch is for the overlay outside it.
            g.nextStratum();
            mapOverlays.renderSavedAreas(g, frame, mapLabels);
            // The names stand over the shape being made and under its sizes and marks, so both stay readable.
            Runnable names = () -> {
                drawLabels(g, mapLabels);
                g.nextStratum();
            };
            if (polygonTool.mode && !polygonTool.draft.isEmpty())
                polygonTool.renderDraft(g, frame, mouseX, mouseY, names);
            // While a shape is being named it shows as it will be saved, without the selection's frame and handles.
            if (dialog == Dialog.AREA_NAME) newAreaWindow.renderPreview(g, frame, mapLabels);
            else if (dialog == Dialog.EXPORT) {
                // Over the areas and their names: what is outside the picture steps back, inside it they stay as is.
                g.nextStratum();
                mapExport.renderThirds(g);
                drawLabels(g, mapLabels);
                g.nextStratum();
                mapExport.renderViewfinder(g, frame);
            } else if (dialog == Dialog.SEARCH) {
                if (state.bounds() != null && polygonTool.draft.isEmpty())
                    mapOverlays.renderBounds(g, frame, mouseX, mouseY, names);
                drawLabels(g, mapLabels);
                g.nextStratum();
                searchWindow.renderMarks(g, frame);
            } else {
                if (dialog == Dialog.IMPORT) mapOverlays.renderIncoming(g, frame, transferWindow.incoming());
                if (state.bounds() != null && polygonTool.draft.isEmpty())
                    mapOverlays.renderBounds(g, frame, mouseX, mouseY, names);
                // The mod's own marks are not part of the picture.
                if (dialog != Dialog.EXPORT) mapOverlays.renderBanners(g, frame);
            }
        }
        if (!enabled() && areaStore.state().showOnMap()) {
            g.nextStratum();
            mapOverlays.renderSavedAreas(g, frame, mapLabels);
        }
        drawLabels(g, mapLabels);
        g.nextStratum();
        // Above area names, so the measurement stays readable over saved areas.
        if (enabled() && rulerTool.mode && dialog != Dialog.EXPORT) {
            rulerTool.renderRuler(g, frame);
            g.nextStratum();
        }
    }

    /** Draws the collected area names on a layer of their own and forgets them. */
    private void drawLabels(GuiGraphicsExtractor g, List<MapLabel> mapLabels) {
        g.nextStratum();
        for (MapLabel entry : mapLabels)
            mapOverlays.mapLabel(g, entry.text(), entry.x(), entry.y(), entry.color(), entry.chosen());
        mapLabels.clear();
    }

    public void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        try {
            drawInterface(g, mouseX, mouseY, delta);
        } catch (RuntimeException error) {
            drawFailed(error);
        }
    }

    private void drawInterface(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        MapBridge.Frame frame = checkedFrame();
        updateVisibility();
        if (enabled() && frame != null) {
            g.nextStratum();
            hotbar.render(g);
            // The menu lies over the map; the plate would only get in its way.
            if (!windows.modal() && !actionMenu.open) selectionTip.render(g, pointerX(mouseX), pointerY(mouseY));
        }
        if (dialog != Dialog.NONE) windows.renderDialog(g);

        EditBox code = field(DialogField.HEX);
        for (AbstractWidget widget : widgets) {
            // The code field of the color popup is drawn over the popup, with it.
            if (widget.visible && !actionMenu.owns(widget) && (widget != code || !colorPick.isOpen()))
                draw(widget, g, mouseX, mouseY, delta);
        }
        g.nextStratum();
        hotbar.renderCurrent(g);
        actionMenu.render(g, mouseX, mouseY, delta);
        if (dialog != Dialog.NONE && !windows.modal()) {
            g.nextStratum();
            windows.window().renderOver(g, windows.dialogRect());
        }
        if (colorPick.isOpen()) {
            g.nextStratum();
            colorPick.render(g);
            draw(code, g, mouseX, mouseY, delta);
        }
        g.nextStratum();
        if (enabled() && frame != null && !actionMenu.open && !dropdown.isOpen())
            hotbar.renderTip(g, pointerX(mouseX), pointerY(mouseY));
        dropdown.render(g, pointerX(mouseX), pointerY(mouseY));
        tutorial.render(g, mouseX, mouseY, delta);
        toasts.render(g);
    }

    static void draw(AbstractWidget widget, GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        // spotless:off
        //? if >=26.1 {
        widget.extractRenderState(g, mouseX, mouseY, delta);
        //?} else {
        /*widget.render(g, mouseX, mouseY, delta);
        *///?}
        // spotless:on
    }

    /**
     * What every widget shows and allows, from the state. It runs after each input event and each frame, so the code
     * that changes the state does not call it.
     */
    void updateVisibility() {
        if (hotbar.toggle == null) return;
        for (AbstractWidget widget : widgets) widget.visible = false;
        if (!dropdown.isOpen()) dropdown.close();
        colorPick.forgetClosed();
        // Exact numbers are a selection's; without one there is nothing to edit.
        if (dialog == Dialog.EXACT && state.phase() != SelectionState.Phase.SELECTED) dialog = Dialog.NONE;
        hotbar.update();
        actionMenu.update();
        windows.showWindowWidgets();
        waypointsWindow.updateWaypointWidgets();
        windows.updateWindowWidgets();
        if (dialog == Dialog.AREA_NAME) newAreaWindow.updateNewAreaWidgets();
        if (dialog == Dialog.AREAS) areasWindow.updateAreaWidgets();
        if (dialog == Dialog.GROUP) groupsWindow.updateGroupWidgets();
        else groupsWindow.dropDraft();
        if (dialog == Dialog.EXACT) exactNumbers.updateWidgets();
        if (dialog == Dialog.BRUSH) brushTool.updateWidgets();
        // A name asked for from the brush keeps what the brush has read.
        else if (dialog != Dialog.AREA_NAME || newAreaWindow.window.returnTo() != Dialog.BRUSH) brushTool.leave();
        windows.layoutDialog();
        selectionTip.update(bridge.exactselection$frame());
        // A hidden field would keep taking the keys meant for the map, such as undo and the tool keys.
        if (screen.getFocused() instanceof AbstractWidget widget && widgets.contains(widget) && !widget.visible)
            focus(null);
        tutorial.update();
    }

    void show(boolean visible, AbstractWidget... targets) {
        for (AbstractWidget widget : targets) widget.visible = visible;
    }

    boolean overNativeWidget(double x, double y) {
        for (var child : screen.children()) {
            if (child instanceof AbstractWidget widget
                    && !widgets.contains(widget)
                    && widget.visible
                    && widget.isMouseOver(x, y)) return true;
        }
        return false;
    }

    public boolean mouseClicked(MouseButtonEvent event, boolean twice) {
        return refreshed(input.mouseClicked(event, twice));
    }

    public boolean mouseReleased(MouseButtonEvent event) {
        return refreshed(input.mouseReleased(event));
    }

    public boolean mouseScrolled(double x, double y, double vertical) {
        return refreshed(input.mouseScrolled(x, y, vertical));
    }

    public void keyReleased(KeyEvent event) {
        input.keyReleased(event);
    }

    public boolean keyPressed(KeyEvent event) {
        return refreshed(input.keyPressed(event));
    }

    public boolean charTyped(CharacterEvent event) {
        return refreshed(input.charTyped(event));
    }

    /** At a low frame rate several events fall into one frame: each must find the widgets as the last one left them. */
    private boolean refreshed(boolean handled) {
        updateVisibility();
        return handled;
    }

    void focus(AbstractWidget target) {
        for (AbstractWidget widget : widgets) widget.setFocused(widget == target);
        screen.setFocused(target);
    }
}
