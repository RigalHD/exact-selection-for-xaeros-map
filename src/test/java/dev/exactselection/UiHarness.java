package dev.exactselection;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2fStack;
import xaero.map.MapProcessor;
import xaero.map.gui.GuiMap;

/** What the interface checks share: a fake screen, reflection into the controller and its parts, and input helpers. */
final class UiHarness {
    private UiHarness() {}

    static final class FixedFont extends Font {
        final StringSplitter widths = new StringSplitter((code, style) -> 6.0f);

        FixedFont() {
            super(null);
        }

        @Override
        public int width(String text) {
            return text.length() * 6;
        }

        @Override
        public int width(FormattedText text) {
            return width(text.getString());
        }

        @Override
        public String plainSubstrByWidth(String text, int width) {
            return text.substring(0, Math.min(text.length(), Math.max(0, width / 6)));
        }

        @Override
        public String plainSubstrByWidth(String text, int width, boolean backwards) {
            int length = Math.min(text.length(), Math.max(0, width / 6));
            return backwards ? text.substring(text.length() - length) : text.substring(0, length);
        }

        @Override
        public StringSplitter getSplitter() {
            return widths;
        }

        @Override
        public List<FormattedCharSequence> split(FormattedText text, int width) {
            return widths.splitLines(text, width, Style.EMPTY).stream()
                    .map(line -> FormattedCharSequence.forward(line.getString(), Style.EMPTY))
                    .toList();
        }
    }

    static final class ClipboardKeyboard extends KeyboardHandler {
        String copied;

        ClipboardKeyboard() {
            super(null);
        }

        @Override
        public void setClipboard(String text) {
            copied = text;
        }
    }

    record DrawEvent(String text, int stratum) {}

    static final class RecordingGraphics extends GuiGraphicsExtractor implements GuiGraphicsBridge {
        Matrix3x2fStack transform;
        GuiRenderState state;
        List<DrawEvent> events;
        int stratum;

        RecordingGraphics() {
            super(null, null, 0, 0);
        }

        @Override
        public Matrix3x2fStack pose() {
            return transform;
        }

        @Override
        public GuiRenderState exactselection$renderState() {
            return state;
        }

        @Override
        public void nextStratum() {
            stratum++;
            state.nextStratum();
        }

        @Override
        public void fill(int x1, int y1, int x2, int y2, int color) {
            // A map label's own background is drawn with it and covers nothing else.
            if (color != 0x8C0A0A0C && color != 0xD90A0A0C) events.add(new DrawEvent(null, stratum));
        }

        @Override
        public void outline(int x, int y, int width, int height, int color) {
            events.add(new DrawEvent(null, stratum));
        }

        @Override
        public void centeredText(Font font, Component text, int x, int y, int color) {
            events.add(new DrawEvent(text.getString(), stratum));
        }

        @Override
        public void text(Font font, String text, int x, int y, int color, boolean shadow) {
            events.add(new DrawEvent(text, stratum));
        }

        @Override
        public void text(Font font, Component text, int x, int y, int color, boolean shadow) {
            events.add(new DrawEvent(text.getString(), stratum));
        }

        @Override
        public void text(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
            StringBuilder line = new StringBuilder();
            text.accept((index, style, point) -> {
                line.appendCodePoint(point);
                return true;
            });
            events.add(new DrawEvent(line.toString(), stratum));
        }

        /** Sprites need the game's atlas; the checks look only at what is drawn over what. */
        @Override
        public void blitSprite(RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height) {
            events.add(new DrawEvent(null, stratum));
        }

        @Override
        public void blitSprite(
                RenderPipeline pipeline, Identifier sprite, int x, int y, int width, int height, int color) {
            events.add(new DrawEvent(null, stratum));
        }
    }

    /** The controller's parts; a member the checks ask of the controller may live in one of them. */
    static List<Object> holders(Object object) throws Exception {
        List<Object> holders = new ArrayList<>(List.of(object));
        if (object instanceof ExactSelectionController) {
            for (Field part : ExactSelectionController.class.getDeclaredFields()) {
                if (!UiPart.class.isAssignableFrom(part.getType())) continue;
                part.setAccessible(true);
                holders.add(part.get(object));
                // The settings window keeps the buttons it shares with Mod Menu's screen apart.
                if (part.get(object) instanceof SettingsWindow settings) holders.add(settings.controls);
            }
        }
        return holders;
    }

    static Object fieldHolder(Object object, String name) throws Exception {
        for (Object holder : holders(object)) {
            try {
                field(holder.getClass(), name);
                return holder;
            } catch (NoSuchFieldException absent) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    static Object get(Object object, String name) throws Exception {
        Object holder = fieldHolder(object, name);
        return field(holder.getClass(), name).get(holder);
    }

    static Field field(Class<?> type, String name) throws Exception {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }

    static void set(Object object, String name, Object value) throws Exception {
        Object holder = fieldHolder(object, name);
        field(holder.getClass(), name).set(holder, value);
    }

    /** A method of the controller or of whichever part now does that job. */
    static Method declared(String name, Class<?>... types) throws Exception {
        List<Class<?>> classes = new ArrayList<>(List.of(ExactSelectionController.class));
        for (Field part : ExactSelectionController.class.getDeclaredFields())
            if (UiPart.class.isAssignableFrom(part.getType())) classes.add(part.getType());
        for (Class<?> type : classes) {
            try {
                Method method = type.getDeclaredMethod(name, types);
                method.setAccessible(true);
                return method;
            } catch (NoSuchMethodException absent) {
            }
        }
        throw new NoSuchMethodException(name);
    }

    /** The object to invoke {@code method} on: {@code object} or the part that declares it. */
    static Object receiver(Object object, Method method) throws Exception {
        for (Object holder : holders(object)) if (method.getDeclaringClass().isInstance(holder)) return holder;
        throw new AssertionError("No receiver for " + method);
    }

    static Object invoke(Object object, String name, Class<?>[] types, Object... args) throws Exception {
        for (Object holder : holders(object)) {
            try {
                Method method = holder.getClass().getDeclaredMethod(name, types);
                method.setAccessible(true);
                Object result = method.invoke(holder, args);
                if (object instanceof ExactSelectionController controller) controller.updateVisibility();
                return result;
            } catch (NoSuchMethodException absent) {
            }
        }
        throw new NoSuchMethodException(name);
    }

    static Object call(Object object, String name) throws Exception {
        return invoke(object, name, new Class<?>[0]);
    }

    static Object call(Object object, String name, int value) throws Exception {
        return invoke(object, name, new Class<?>[] {int.class}, value);
    }

    static Object call(Object object, String name, int a, int b, int c) throws Exception {
        return invoke(object, name, new Class<?>[] {int.class, int.class, int.class}, a, b, c);
    }

    static Object call(Object object, String name, boolean value) throws Exception {
        return invoke(object, name, new Class<?>[] {boolean.class}, value);
    }

    static void press(ExactSelectionController controller, String name) throws Exception {
        if (dockedOpen(controller) && name.equals("managementClose")) {
            key(controller, InputConstants.KEY_ESCAPE, 0);
            controller.updateVisibility();
        } else if (dockedOpen(controller) && (name.equals("managementUndo") || name.equals("managementRedo"))) {
            int shift = name.equals("managementRedo") ? InputConstants.MOD_SHIFT : 0;
            key(controller, InputConstants.KEY_Z, InputConstants.MOD_CONTROL | shift);
            controller.updateVisibility();
        } else press(controller, (Button) get(controller, name), name);
    }

    static void press(ExactSelectionController controller, Button button, String name) throws Exception {
        // A press goes around the input events, so it does what they and the frame before it would.
        controller.updateVisibility();
        require(
                button.visible && button.active,
                "Button is unavailable: " + name + ", window=" + get(controller, "dialog"));
        button.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
        controller.updateVisibility();
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    /** Types into a field of the exact numbers and presses Enter; the numbers stay open. */
    static void exact(ExactSelectionController controller, ExactSelectionController.DialogField field, String value)
            throws Exception {
        if (!window(controller).equals("EXACT")) controller.exactNumbers.open(null);
        controller.updateVisibility();
        require(window(controller).equals("EXACT"), "The exact numbers did not open");
        EditBox box = controller.field(field);
        controller.screen.setFocused(box);
        box.setValue(value);
        key(controller, InputConstants.KEY_RETURN, 0);
        controller.updateVisibility();
    }

    static EditBox text(ExactSelectionController controller, int index) throws Exception {
        return ((EditBox[]) get(controller, "dialogFields"))[index];
    }

    static void enter(ExactSelectionController controller, GuiMap map, int index, String value) throws Exception {
        EditBox box = text(controller, index);
        box.setValue(value);
        controller.updateVisibility();
        map.setFocused(box);
        controller.keyPressed(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
    }

    static String window(ExactSelectionController controller) throws Exception {
        return get(controller, "dialog").toString();
    }

    static void row(ExactSelectionController controller, int index, boolean toggle) throws Exception {
        clickRow(controller, index, toggle ? InputConstants.MOD_CONTROL : 0);
        // Separate clicks, whatever time passes here between them: never the two of a double click.
        set(controller, "lastRowId", null);
    }

    /** Opens a group's window by a right click on its tab. */
    static void groupWindow(ExactSelectionController controller, String id) throws Exception {
        controller.updateVisibility();
        AreasWindow window = areas(controller);
        Rect tab = window.tabRect(window.tabs().indexOf(id));
        MouseButtonEvent event = new MouseButtonEvent(
                tab.x() + 15, tab.y() + 12, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0));
        controller.mouseClicked(event, false);
        controller.mouseReleased(event);
        controller.updateVisibility();
        require(window(controller).equals("GROUP"), "The group's window did not open");
    }

    /** A right click on a dye of the card, which opens the popup with a color of one's own. */
    static void ownColor(ExactSelectionController controller, int index) throws Exception {
        controller.updateVisibility();
        Rect window = (Rect) call(controller, "dialogRect");
        Rect dye = ColorPick.dyeRect(window.x() + 8, areas(controller).dyesTop(window), index);
        MouseButtonEvent event = new MouseButtonEvent(
                dye.x() + 9, dye.y() + 9, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0));
        controller.mouseClicked(event, false);
        controller.mouseReleased(event);
        controller.updateVisibility();
        require(((ColorPick) get(controller, "colorPick")).isOpen(), "The own color popup did not open");
    }

    /** Drags the row of the area at {@code index} onto the tab of a group. */
    static void dragToTab(ExactSelectionController controller, int index, String tab) throws Exception {
        AreasWindow window = areas(controller);
        controller.updateVisibility();
        Rect row = window.rowRect(index), to = window.tabRect(window.tabs().indexOf(tab));
        MouseButtonInfo button = new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0);
        controller.mouseClicked(new MouseButtonEvent(row.x() + 40, row.y() + 9, button), false);
        controller.mouseReleased(new MouseButtonEvent(to.x() + 15, to.y() + 12, button));
        controller.updateVisibility();
        set(controller, "lastRowId", null);
    }

    /** Unchecks every area of the Areas window: its button for several, a Ctrl click for one. */
    static void unselect(ExactSelectionController controller) throws Exception {
        AreasWindow window = areas(controller);
        controller.updateVisibility();
        if (window.selectedAreaIds.size() > 1) press(controller, "areaClearSelection");
        else if (!window.selectedAreaIds.isEmpty()) {
            List<?> shown = window.displayedAreas();
            for (int i = 0; i < shown.size(); i++)
                if (window.selectedAreaIds.contains(((SavedAreaStore.Area) shown.get(i)).id())) {
                    row(controller, i, true);
                    return;
                }
        }
    }

    /** Checks only {@code id} in the open Areas window, as a click on its row name would. */
    static void pick(ExactSelectionController controller, SavedAreaStore store, String id) throws Exception {
        List<SavedAreaStore.Area> areas = store.state().areas();
        for (int i = 0; i < areas.size(); i++)
            if (areas.get(i).id().equals(id)) {
                row(controller, i, false);
                return;
            }
        throw new AssertionError("No area " + id);
    }

    /** Legacy flows expect immediate writes: autosave every property except the territory shape. */
    static void autosaveProperties(ExactSelectionController controller) throws Exception {
        ModSettings autosave = (ModSettings) get(controller, "autosave");
        autosave.set(
                true,
                ModSettings.Field.NAME,
                ModSettings.Field.GROUP,
                ModSettings.Field.COLOR,
                ModSettings.Field.OPACITY);
        autosave.set(false, ModSettings.Field.GEOMETRY);
    }

    static void checkLayout(ExactSelectionController controller) throws Exception {
        call(controller, "layoutDialog");
        int[] rect = dialogRect(controller);
        // The hotbar and the tool's switch stand outside the window, which only a docked one leaves shown.
        Hotbar hotbar = (Hotbar) get(controller, "hotbar");
        Rect bar = hotbar.bar;
        List<AbstractWidget> visible = ((List<?>) get(controller, "widgets"))
                .stream()
                        .map(AbstractWidget.class::cast)
                        .filter(w -> w.visible && w != hotbar.toggle)
                        // The tabs of the Areas window stand above it.
                        .filter(w -> !(w instanceof SkinButton button && button.look == SkinButton.Look.TAB))
                        .filter(w -> bar == null || !bar.contains(w.getX(), w.getY()))
                        .toList();
        if (bar != null)
            require(
                    !bar.overlaps(new Rect(rect[0], rect[1], rect[2], rect[3])),
                    "The window lies over the hotbar: " + bar);
        for (AbstractWidget widget : visible) {
            require(
                    widget.getX() >= rect[0]
                            && widget.getY() >= rect[1]
                            && widget.getX() + widget.getWidth() <= rect[0] + rect[2]
                            && widget.getY() + widget.getHeight() <= rect[1] + rect[3] - 2,
                    "Widget outside " + window(controller) + ": "
                            + widget.getMessage().getString());
            for (AbstractWidget other : visible) {
                if (widget == other) continue;
                boolean overlap = widget.getX() < other.getX() + other.getWidth()
                        && widget.getX() + widget.getWidth() > other.getX()
                        && widget.getY() < other.getY() + other.getHeight()
                        && widget.getY() + widget.getHeight() > other.getY();
                require(
                        !overlap,
                        "Overlapping widgets in " + window(controller) + ": "
                                + widget.getMessage().getString() + " / "
                                + other.getMessage().getString());
            }
        }
    }

    /** The hotbar, the strip, the tooltip and the messages stay on the screen and clear of each other. */
    static void checkMainLayout(ExactSelectionController controller, GuiMap map) throws Exception {
        controller.updateVisibility();
        Hotbar hotbar = (Hotbar) get(controller, "hotbar");
        SelectionTip tip = (SelectionTip) get(controller, "selectionTip");
        Toasts toasts = (Toasts) get(controller, "toasts");
        List<Rect> parts = new ArrayList<>();
        for (Rect part : new Rect[] {hotbar.bar, hotbar.strip, tip.rect}) if (part != null) parts.add(part);
        for (int i = 0; i < toasts.shown.size(); i++) parts.add(toasts.rect(i));
        require(hotbar.bar != null, "No hotbar with the tool on");
        for (Rect a : parts) {
            require(
                    a.x() >= 0 && a.y() >= 0 && a.right() <= map.width && a.bottom() <= map.height,
                    "Outside the screen " + map.width + "x" + map.height + ": " + a);
            for (Rect b : parts)
                require(
                        // A message lies over the tooltip for its few seconds on a small screen.
                        a == b || a == tip.rect || b == tip.rect || !overlap(a, b),
                        "Overlapping at " + map.width + ": " + a + " / " + b);
        }
        if (tip.rect != null) require(!overlap(tip.rect, hotbar.bar), "The tooltip covers the hotbar at " + map.width);
        for (SkinButton slot : hotbar.slots)
            require(
                    slot.visible
                            && hotbar.bar.contains(slot.getX(), slot.getY())
                            && hotbar.bar.contains(slot.getX() + 19, slot.getY() + 19),
                    "A slot outside the hotbar: " + slot.getMessage().getString());
    }

    private static boolean overlap(Rect a, Rect b) {
        return a.x() < b.right() && b.x() < a.right() && a.y() < b.bottom() && b.y() < a.bottom();
    }

    /** Clicks the tooltip's line with this label, as the user would. */
    static void clickTip(ExactSelectionController controller, String key) throws Exception {
        controller.updateVisibility();
        Rect row = ((SelectionTip) get(controller, "selectionTip")).rowRect(key);
        require(row != null, "The tooltip has no line " + key);
        mapClick(controller, row.x() + row.width() / 2.0, row.y() + 5, InputConstants.MOUSE_BUTTON_LEFT);
        controller.updateVisibility();
    }

    /** The newest message that offers to open a file; null when there is none. */
    static Toasts.Toast fileToast(ExactSelectionController controller) throws Exception {
        List<Toasts.Toast> shown = ((Toasts) get(controller, "toasts")).shown;
        for (int i = shown.size() - 1; i >= 0; i--) if (shown.get(i).action != null) return shown.get(i);
        return null;
    }

    static Object polygon(Object controller) throws Exception {
        return get(controller, "polygonTool");
    }

    static Object ruler(Object controller) throws Exception {
        return get(controller, "rulerTool");
    }

    static Object uncheckedGet(Object object, String name) {
        try {
            return get(object, name);
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }

    static MouseButtonEvent left(int x, int y, int modifiers) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, modifiers));
    }

    static MouseButtonEvent right(int x, int y) {
        return new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_RIGHT, 0));
    }

    static void clickMap(ExactSelectionController controller, int x, int y, int modifiers) {
        require(controller.mouseClicked(left(x, y, modifiers), false), "Map click was not captured");
        controller.mouseReleased(left(x, y, modifiers));
    }

    static void key(ExactSelectionController controller, int key, int modifiers) {
        controller.keyPressed(new KeyEvent(key, 0, modifiers));
    }

    static void doubleClickMap(ExactSelectionController controller, int x, int y, int modifiers) {
        clickMap(controller, x, y, modifiers);
        require(controller.mouseClicked(left(x, y, modifiers), true), "Double click was not captured");
        controller.mouseReleased(left(x, y, modifiers));
    }

    static SelectionBounds dragHandle(
            ExactSelectionController controller, SelectionBounds start, int fromX, int fromY, int toX, int toY) {
        SelectionState selection = (SelectionState) uncheckedGet(controller, "state");
        selection.set(start);
        // The frame that draws the new selection also moves the tooltip beside it.
        controller.updateVisibility();
        controller.mouseClicked(left(fromX, fromY, 0), false);
        controller.mouseReleased(left(toX, toY, 0));
        return selection.bounds();
    }

    static final class FakeWaypoints implements WaypointAccess {
        final Object world = new Object(), set = new Object();
        final List<Point> points = new ArrayList<>();

        FakeWaypoints() {
            points.add(new Point(new Object(), 0, 64, 0, "First", false, true));
            points.add(new Point(new Object(), 10, 64, 10, "Second", false, true));
            points.add(new Point(new Object(), 100, 64, 100, "Outside", false, true));
        }

        @Override
        public Snapshot all(MapBridge.Context context) {
            return new Snapshot(world, set, "test", points);
        }

        @Override
        public Snapshot select(MapBridge.Context context, AreaGeometry geometry) {
            return new Snapshot(
                    world,
                    set,
                    "test",
                    points.stream()
                            .filter(p -> geometry.containsBlockCenter(p.x(), p.z()))
                            .toList());
        }

        @Override
        public Snapshot captureSet(Snapshot snapshot) {
            return snapshot == null ? null : new Snapshot(world, set, "test", snapshot.points(), points);
        }

        @Override
        public int colorRgb(int index) {
            return index * 0x10101;
        }

        @Override
        public void edit(Snapshot snapshot, List<Point> from, List<Point> to) {
            for (Point p : from) if (!points.contains(p)) throw new IllegalStateException("stale point");
            for (int i = 0; i < from.size(); i++) points.set(points.indexOf(from.get(i)), to.get(i));
        }

        @Override
        public void delete(Snapshot snapshot) {
            points.removeAll(snapshot.points());
        }

        @Override
        public void restore(Snapshot snapshot) {
            points.addAll(snapshot.points());
        }

        @Override
        public Point create(MapBridge.Context c, int x, int y, int z, String n) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Point recreate(MapBridge.Context c, Point p) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void removeCreated(MapBridge.Context c, Point p) {
            throw new UnsupportedOperationException();
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static Object dialog(ExactSelectionController controller, String name) throws Exception {
        return Enum.valueOf((Class) field(controller.getClass(), "dialog").getType(), name);
    }

    /** The Areas window's copy buttons in the order of {@code AreasWindow.AreaCopy}. */
    @SuppressWarnings("unchecked")
    static AreasWindow areas(ExactSelectionController controller) throws Exception {
        return (AreasWindow) get(controller, "areasWindow");
    }

    /** Opens the list of values the card's picture offers to copy. */
    static List<String> copyChoices(ExactSelectionController controller) throws Exception {
        controller.updateVisibility();
        click(controller, areas(controller).shapeRect());
        return ((Dropdown) get(controller, "dropdown"))
                .choices().stream().map(c -> c.text().getString()).toList();
    }

    /** Copies one value of the card's picture by its choice's text. */
    static void copyShape(ExactSelectionController controller, String key) throws Exception {
        copyChoices(controller);
        choose(controller, "exactselection." + key);
    }

    /** A click on the card's line of the area (0), the perimeter (1) or the overlap (2). */
    static void clickMetric(ExactSelectionController controller, int index) throws Exception {
        controller.updateVisibility();
        click(controller, areas(controller).metricRect(index));
    }

    /** A click on the fill slider where it means {@code percent}. */
    static void fill(ExactSelectionController controller, int percent) throws Exception {
        controller.updateVisibility();
        Rect track = areas(controller).sliderTrack((Rect) call(controller, "dialogRect"));
        click(controller, track.x() + 4 + (track.width() - 8) * percent / 100.0, track.y() + 7, 0);
    }

    /** A click on the dye at {@code index} of the card's palette. */
    static void dye(ExactSelectionController controller, int index) throws Exception {
        controller.updateVisibility();
        Rect window = (Rect) call(controller, "dialogRect");
        click(controller, ColorPick.dyeRect(window.x() + 8, areas(controller).dyesTop(window), index));
    }

    /** The open window's rectangle as {x, y, width, height}. */
    static int[] dialogRect(Object controller) throws Exception {
        return array((Rect) call(controller, "dialogRect"));
    }

    private static int[] array(Rect r) {
        return new int[] {r.x(), r.y(), r.width(), r.height()};
    }

    static void mapClick(ExactSelectionController controller, double x, double y, int button) throws Exception {
        controller.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)), false);
        controller.mouseReleased(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)));
    }

    /**
     * A controller with the tool on, its own widgets alone on the map, and one saved 100 x 100 area at the map center.
     */
    static ExactSelectionController toolOn(
            GuiMap map,
            MapBridge bridge,
            Minecraft minecraft,
            Path directory,
            MapBridge.Context context,
            boolean showOnMap,
            String folder)
            throws Exception {
        SavedAreaStore store = new SavedAreaStore(Files.createDirectories(directory.resolve(folder)));
        store.useContext(context);
        store.replace(new SavedAreaStore.State(
                List.of(SavedAreaStore.create("Saved", new SelectionBounds(0, 0, 99, 99), 0x123456, 25, null)),
                List.of(),
                showOnMap,
                showOnMap));
        set(map, "children", new ArrayList<>());
        ExactSelectionController controller = new ExactSelectionController(map, bridge, minecraft, store, null);
        controller.init();
        call(controller, "toggle");
        call(controller, "updateVisibility");
        return controller;
    }

    /** A bridge that reports what the tool asked the map to do, and can stand for a screen before its first frame. */
    static final class RecordingBridge implements MapBridge {
        final MapBridge map;
        boolean noFrame, closed;
        double[] camera;

        RecordingBridge(MapBridge map) {
            this.map = map;
        }

        @Override
        public Frame exactselection$frame() {
            return noFrame ? null : map.exactselection$frame();
        }

        @Override
        public MapProcessor exactselection$processor() {
            return map.exactselection$processor();
        }

        @Override
        public void exactselection$pan(double dx, double dy) {}

        @Override
        public void exactselection$clearNativeInput() {}

        @Override
        public void exactselection$moveCamera(double x, double z, double pixelsPerBlock) {
            camera = new double[] {x, z, pixelsPerBlock};
        }

        @Override
        public void exactselection$closeMap() {
            closed = true;
        }
    }

    static List<?> draft(ExactSelectionController controller) throws Exception {
        return (List<?>) get(polygon(controller), "draft");
    }

    static void drawContour(ExactSelectionController controller) throws Exception {
        for (int[] point : new int[][] {{100, 280}, {160, 280}, {220, 320}, {200, 345}, {120, 345}})
            mapClick(controller, point[0], point[1], InputConstants.MOUSE_BUTTON_LEFT);
        require(draft(controller).size() == 5, "The contour was not drawn");
    }

    static boolean drawsLabel(ExactSelectionController controller, Allocator unsafe, String text) throws Exception {
        return drawsLabel(controller, unsafe, text, 600, 330);
    }

    static boolean drawsLabel(
            ExactSelectionController controller, Allocator unsafe, String text, int mouseX, int mouseY)
            throws Exception {
        RecordingGraphics graphics = (RecordingGraphics) unsafe.allocateInstance(RecordingGraphics.class);
        graphics.events = new ArrayList<>();
        graphics.transform = new Matrix3x2fStack(16);
        graphics.state = new GuiRenderState();
        controller.renderMapOverlays(graphics, mouseX, mouseY);
        return graphics.events.stream()
                .anyMatch(event -> event.text() != null && event.text().contains(text));
    }

    static void reopen(GuiMap map, ExactSelectionController controller, MapBridge bridge) throws Exception {
        controller.suspend();
        declared("useScreen", GuiMap.class, MapBridge.class).invoke(controller, map, bridge);
        set(map, "children", new ArrayList<>());
        controller.init();
    }

    static Path areaFile(SavedAreaStore store) throws Exception {
        try (var files = Files.list(store.root().resolve("xaero-exact-selection"))) {
            return files.filter(path -> path.toString().endsWith(".json"))
                    .findFirst()
                    .orElseThrow();
        }
    }

    /** A click on the row of the area at {@code index} of the list, as the Areas window places it. */
    static void clickRow(ExactSelectionController controller, int index, int modifiers) throws Exception {
        AreasWindow window = areas(controller);
        // A low screen shows fewer rows: bring the wanted one into view, as the wheel would.
        if (window.rowRect(index) == null && index < window.displayedAreas().size())
            window.areaScroll =
                    Math.max(0, Math.min(index, window.displayedAreas().size() - window.rows()));
        Rect row = window.rowRect(index);
        require(row != null, "No row " + index + " is shown");
        click(controller, row.x() + 40, row.y() + 9, modifiers);
    }

    /** A left click that is let go at once. */
    static void click(ExactSelectionController controller, double x, double y, int modifiers) throws Exception {
        MouseButtonEvent event =
                new MouseButtonEvent(x, y, new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, modifiers));
        controller.updateVisibility();
        controller.mouseClicked(event, false);
        controller.mouseReleased(event);
        controller.updateVisibility();
    }

    static void click(ExactSelectionController controller, Rect place) throws Exception {
        click(controller, place.x() + place.width() / 2.0, place.y() + place.height() / 2.0, 0);
    }

    /** Chooses the entry of the open drop-down whose text is {@code text}. */
    static void choose(ExactSelectionController controller, String text) throws Exception {
        Dropdown dropdown = (Dropdown) get(controller, "dropdown");
        for (int i = 0; i < dropdown.choices().size(); i++)
            if (dropdown.choices().get(i).text().getString().equals(text)) {
                click(controller, dropdown.choiceRect(i));
                return;
            }
        throw new AssertionError("No choice " + text + " in " + dropdown.choices());
    }

    /** Whether the Areas or a group's window is open: they have no close button, and their undo is the hotbar's. */
    private static boolean dockedOpen(ExactSelectionController controller) throws Exception {
        String dialog = get(controller, "dialog").toString();
        return dialog.equals("AREAS") || dialog.equals("GROUP") || dialog.equals("IMPORT") || dialog.equals("SETTINGS");
    }

    static Set<String> checkedNames(ExactSelectionController controller, SavedAreaStore store) throws Exception {
        Set<?> ids = (Set<?>) get(controller, "selectedAreaIds");
        Set<String> names = new java.util.TreeSet<>();
        for (SavedAreaStore.Area area : store.state().areas()) if (ids.contains(area.id())) names.add(area.name());
        return names;
    }
}
