package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SelectionTip.Metric;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** The actions of a selection or a saved area, as eight slots in a ring around the pointer. */
final class ActionWheel extends UiPart {
    private static final int RADIUS = 56, SMALL_RADIUS = 44, SLOT = 28, CHOSEN_SLOT = 32, DEAD = 18;
    /** How long the right button rests before the ring opens under it, and how far it may stray meanwhile. */
    private static final int HOLD = 180, REST = 4;

    private static final int PLATE = 0xD10A0A0C;

    SkinButton quickMenuSave, sizeButton, moveButton, quickMenuClear, centerButton;
    SkinButton quickMenuWaypoints, quickMenuSearch, quickMenuPicture;
    SkinButton quickMenuEdit, quickMenuName, quickMenuGroup, quickMenuDelete, quickMenuHide;
    SkinButton quickMenuLower, quickMenuRaise, quickMenuColor;
    /** The plate in the middle; a click copies the area. */
    SkinButton quickInfoSize;

    boolean quickMenu;
    /** The ring opened under a button that is still held down. */
    boolean wheelHeld;

    private final List<SkinButton> wheelButtons = new ArrayList<>();
    /** The saved area the ring opened on; null when it opened on the selection. */
    private String zoneId;

    private int atX, atY, ringX, ringY;
    /** When the right button went down on something with actions; 0 when no press waits. */
    private long restingSince;

    private double restX, restY;
    private List<String> middleLines = List.of();
    private int middleColor;

    ActionWheel(ExactSelectionController ui) {
        super(ui);
    }

    void closeMenu() {
        quickMenu = wheelHeld = false;
        for (SkinButton button : wheelButtons) button.visible = false;
    }

    /** The saved area the ring acts on: the one it opened on, or the territory being edited. */
    Area menuArea() {
        return zoneId != null ? ui.areasWindow.area(zoneId) : ui.areasWindow.editedArea();
    }

    /** The saved area whose name the open ring shows in its middle, or null. */
    String namedArea() {
        return quickMenu ? zoneId : null;
    }

    /** Whether the finished selection or a saved area lies at the point, with nothing else going on. */
    private boolean offers(MapBridge.Frame frame, double x, double y) {
        return frame != null
                && ui.dialog == Dialog.NONE
                && ui.gesture == null
                && ui.polygonTool.draft.isEmpty()
                && (ui.insideBounds(frame, x, y) || ui.areasWindow.areaAt(frame, x, y) != null);
    }

    /** Opens the ring at the point when the finished selection or a saved area is there. */
    boolean openQuickMenu(MapBridge.Frame frame, double x, double y) {
        if (!offers(frame, x, y)) return false;
        Area zone = ui.insideBounds(frame, x, y) ? null : ui.areasWindow.areaAt(frame, x, y);
        zoneId = zone == null ? null : zone.id();
        quickMenu = true;
        atX = (int) x;
        atY = (int) y;
        return true;
    }

    /** Opens the ring for an area found elsewhere, in the middle of the screen, where the map has just put it. */
    void openFor(Area area) {
        zoneId = area.id();
        quickMenu = true;
        atX = ui.screen.width / 2;
        atY = ui.screen.height / 2;
    }

    /** The right button went down on the map. */
    void press(MapBridge.Frame frame, double x, double y) {
        restingSince = offers(frame, x, y) ? Util.getMillis() : 0;
        restX = x;
        restY = y;
    }

    /** Each frame: a button that rested long enough opens the ring under it; one that moved pans the map. */
    void tick() {
        if (restingSince == 0) return;
        if (!ui.dragging || Math.hypot(ui.lastMouseX - restX, ui.lastMouseY - restY) > REST) restingSince = 0;
        else if (Util.getMillis() - restingSince >= HOLD) {
            restingSince = 0;
            if (openQuickMenu(ui.checkedFrame(), restX, restY)) {
                wheelHeld = true;
                // The map stays put under the ring.
                ui.dragging = false;
                ui.updateVisibility();
            }
        }
    }

    /** The held button was let go: over a slot it does its action, in the middle the ring stays. */
    void release(double x, double y) {
        wheelHeld = false;
        int slot = slotAt(x, y, true);
        if (slot >= 0) run(slot);
    }

    /** A press while the ring is open: on a slot it does its action, in the middle it copies, elsewhere it closes. */
    void click(MouseButtonEvent event) {
        double x = event.x(), y = event.y();
        if (middleRect().contains(x, y)) use(quickInfoSize);
        else {
            int slot = slotAt(x, y, false);
            if (slot >= 0) run(slot);
            else if (Math.hypot(x - ringX, y - ringY) > DEAD) closeMenu();
        }
    }

    /** The digits 1–8 choose the slots. */
    boolean pressDigit(int slot) {
        if (slot < 0 || slot >= 8) return false;
        run(slot);
        return true;
    }

    private void run(int slot) {
        use(slots().get(slot));
    }

    private void use(SkinButton button) {
        ui.updateVisibility();
        if (!button.visible || !button.active) return;
        button.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
        ui.updateVisibility();
    }

    /** The slots clockwise from the top. */
    private List<SkinButton> slots() {
        return zoneId == null
                ? List.of(
                        quickMenuSave,
                        quickMenuPicture,
                        sizeButton,
                        moveButton,
                        quickMenuClear,
                        centerButton,
                        quickMenuWaypoints,
                        quickMenuSearch)
                : List.of(
                        quickMenuEdit,
                        quickMenuName,
                        quickMenuGroup,
                        quickMenuPicture,
                        quickMenuDelete,
                        quickMenuHide,
                        ui.shiftDown ? quickMenuRaise : quickMenuLower,
                        quickMenuColor);
    }

    private int radius() {
        return ui.screen.height < 260 ? SMALL_RADIUS : RADIUS;
    }

    private int slotX(int slot) {
        return ringX + (int) Math.round(radius() * Math.sin(Math.toRadians(45 * slot)));
    }

    private int slotY(int slot) {
        return ringY - (int) Math.round(radius() * Math.cos(Math.toRadians(45 * slot)));
    }

    /**
     * The slot the pointer picks by its direction from the middle, or -1. Beyond the ring and its names nothing is
     * picked, unless the button that opened the ring is still held.
     */
    private int slotAt(double x, double y, boolean anywhere) {
        List<SkinButton> slots = slots();
        // A name is part of its slot where all of them show.
        for (int i = 0; i < 8; i++) if (radius() == RADIUS && nameRect(slots, i).contains(x, y)) return i;
        double dx = x - ringX, dy = y - ringY, distance = Math.hypot(dx, dy);
        if (distance <= DEAD || (!anywhere && distance > radius() + SLOT)) return -1;
        return Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(dx, -dy)) / 45), 8);
    }

    /** On a low screen only the chosen slot has its name. */
    private boolean named(int slot, int chosen) {
        return radius() == RADIUS || slot == chosen;
    }

    /** Above and below the ring a name is centred on its slot; beside it, it stands next to the slot. */
    private Rect nameRect(List<SkinButton> slots, int slot) {
        int width = ui.mc.font.width(slots.get(slot).getMessage()) + 6, half = SLOT / 2;
        int x = slotX(slot), y = slotY(slot);
        if (slot == 0) return new Rect(x - width / 2, y - half - 15, width, 10);
        if (slot == 4) return new Rect(x - width / 2, y + half + 5, width, 10);
        return new Rect(slot < 4 ? x + half + 4 : x - half - 4 - width, y - 5, width, 10);
    }

    private Rect middleRect() {
        int width = 0;
        for (String line : middleLines) width = Math.max(width, ui.mc.font.width(line));
        int height = 10 * middleLines.size();
        return new Rect(ringX - width / 2 - 3, ringY - height / 2, width + 6, height);
    }

    /** What the ring shows and allows; it runs after every event and every frame. */
    void update() {
        boolean finished = ui.state.phase() == SelectionState.Phase.SELECTED && ui.state.bounds() != null;
        boolean editable = finished && ui.polygonTool.draft.isEmpty() && !ui.holding();
        boolean polygon = ui.state.geometry() instanceof PolygonGeometry;
        sizeButton.active = editable && !polygon;
        moveButton.active = centerButton.active = editable;
        if (quickMenu
                && (!ui.enabled()
                        || ui.dialog != Dialog.NONE
                        || ui.gesture != null
                        || (zoneId == null ? !finished : menuArea() == null))) closeMenu();
        if (!quickMenu) return;
        if (zoneId == null) describeSelection(polygon);
        else describeArea(menuArea());
        arrange();
    }

    private void describeSelection(boolean polygon) {
        boolean editing = ui.areasWindow.editedArea() != null;
        quickMenuSave.setMessage(ui.tr(editing ? "wheel_update" : "wheel_save"));
        allow(quickMenuSave, ui.hotbar.canSave(), ui.loadFailed ? ui.loadFailedKey() : "wheel_unchanged");
        allow(quickMenuPicture, ui.mapExport.canExportSelection(), "shot_running");
        allow(sizeButton, sizeButton.active, polygon ? "wheel_polygon_size" : null);
        allow(quickMenuWaypoints, ui.waypoints != null, "minimap_missing");
        SelectionBounds b = ui.state.bounds();
        middleLines =
                List.of(polygon ? number(ui.state.geometry().area()) : number(b.width()) + " × " + number(b.length()));
        middleColor = Skin.TITLE;
    }

    private void describeArea(Area area) {
        boolean closed = area.geometry().closed(), writable = !ui.loadFailed;
        allow(quickMenuEdit, closed && writable, closed ? ui.loadFailedKey() : "wheel_route_borders");
        for (SkinButton button : List.of(quickMenuName, quickMenuGroup, quickMenuColor, quickMenuDelete, quickMenuHide))
            allow(button, writable, ui.loadFailedKey());
        allow(
                quickMenuPicture,
                closed && writable && !ui.mapExport.exportRunning,
                !closed ? "wheel_route_picture" : writable ? "shot_running" : ui.loadFailedKey());
        allow(quickMenuRaise, writable && ui.areaEdits.nextLayer(area, 1) >= 0, "wheel_top_layer");
        allow(quickMenuLower, writable && ui.areaEdits.nextLayer(area, -1) >= 0, "wheel_bottom_layer");
        middleLines = List.of(
                Skin.fit(ui.mc.font, area.name(), 70),
                closed
                        ? number(area.geometry().area())
                        : SelectionTip.shown(
                                SelectionTip.formatLength(area.geometry().perimeter())));
        middleColor = Skin.readable(area.color() & 0xFFFFFF);
    }

    /** Written as the tip beside the selection writes it. */
    private static String number(double value) {
        return SelectionTip.shown(SelectionTip.formatNumber(value));
    }

    /** A slot that cannot be used is faded and says why under the pointer. */
    private void allow(SkinButton button, boolean allowed, String reason) {
        button.active = allowed;
        ui.tip(button, allowed || reason == null ? null : ui.tr(reason));
    }

    private void arrange() {
        List<SkinButton> slots = slots();
        int widest = 0;
        for (SkinButton slot : slots) widest = Math.max(widest, ui.mc.font.width(slot.getMessage()) + 6);
        ringX = inside(atX, radius() + CHOSEN_SLOT / 2 + 6 + widest, ui.screen.width);
        ringY = inside(atY, radius() + CHOSEN_SLOT / 2 + 14, ui.screen.height);
        int chosen = middleRect().contains(ui.lastMouseX, ui.lastMouseY)
                ? -1
                : slotAt(ui.lastMouseX, ui.lastMouseY, wheelHeld);
        for (int i = 0; i < 8; i++) {
            SkinButton button = slots.get(i);
            button.on = i == chosen;
            button.digit = String.valueOf(i + 1);
            int size = button.on ? CHOSEN_SLOT : SLOT;
            place(button, slotX(i) - size / 2, slotY(i) - size / 2, size, size);
            button.visible = true;
        }
        Rect plate = middleRect();
        place(quickInfoSize, plate.x(), plate.y(), plate.width(), plate.height());
        quickInfoSize.visible = true;
    }

    private static int inside(int at, int margin, int size) {
        return size < 2 * margin ? size / 2 : Math.max(margin, Math.min(size - margin, at));
    }

    /** Its widgets, which the screen leaves for the ring to draw over everything else on the map. */
    boolean owns(Object widget) {
        return quickMenu && wheelButtons.contains(widget);
    }

    void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (!quickMenu) return;
        Font font = ui.mc.font;
        g.nextStratum();
        List<SkinButton> slots = slots();
        int chosen = -1;
        for (int i = 0; i < 8; i++) {
            if (slots.get(i).on) chosen = i;
            ExactSelectionController.draw(slots.get(i), g, mouseX, mouseY, delta);
        }
        for (int i = 0; i < 8; i++) {
            if (!named(i, chosen)) continue;
            Rect name = nameRect(slots, i);
            SkinButton slot = slots.get(i);
            g.fill(name.x(), name.y(), name.right(), name.bottom(), PLATE);
            int color = i == chosen ? Skin.GOLD : slot.active ? Skin.TITLE : Skin.MUTED;
            g.text(font, slot.getMessage(), name.x() + 3, name.y() + 1, color, false);
        }
        Rect plate = middleRect();
        g.fill(plate.x(), plate.y(), plate.right(), plate.bottom(), PLATE);
        for (int i = 0; i < middleLines.size(); i++) {
            String line = middleLines.get(i);
            g.text(
                    font,
                    line,
                    ringX - font.width(line) / 2,
                    plate.y() + 1 + 10 * i,
                    i == 0 ? middleColor : Skin.TITLE,
                    false);
        }
    }

    private SkinButton slot(Item item, String key, Runnable action) {
        SkinButton button = new SkinButton(SkinButton.Look.WHEEL, item, ui.tr(key), b -> action.run());
        wheelButtons.add(button);
        ui.widgets.add(button);
        return button;
    }

    /** An action on the area the ring opened on, which closes the ring first. */
    private Runnable onArea(java.util.function.Consumer<Area> action) {
        return () -> {
            Area area = menuArea();
            closeMenu();
            if (area != null) action.accept(area);
        };
    }

    /** An action on the selection, which closes the ring first. */
    private Runnable closing(Runnable action) {
        return () -> {
            closeMenu();
            action.run();
        };
    }

    private void moveLayer(int direction) {
        Area area = menuArea();
        if (area != null) ui.areaEdits.moveLayer(area, direction);
    }

    void createMenuWidgets() {
        quickMenuSave = slot(Item.EMERALD, "wheel_save", closing(() -> ui.hotbar.quickSave()));
        quickMenuPicture = slot(Item.PAINT, "wheel_picture", () -> {
            Area area = zoneId == null ? null : menuArea();
            closeMenu();
            if (area == null) ui.mapExport.exportFromHotbar();
            else ui.mapExport.exportArea(area, Dialog.NONE);
        });
        sizeButton = slot(Item.ANVIL, "wheel_size", closing(() -> ui.exactNumbers.open(DialogField.WIDTH)));
        moveButton = slot(Item.PISTON, "wheel_shift", closing(() -> ui.exactNumbers.open(null)));
        quickMenuClear = slot(Item.LAVA, "wheel_clear", closing(ui::reset));
        centerButton = slot(Item.COMPASS, "wheel_center", closing(() -> ui.exactNumbers.open(null)));
        quickMenuWaypoints =
                slot(Item.BANNER, "tool_waypoints", closing(() -> ui.waypointsWindow.openWaypointsInside()));
        quickMenuSearch = slot(Item.SPY, "tool_search", closing(() -> ui.searchWindow.openSearch()));

        quickMenuEdit = slot(Item.FEATHER, "button_borders", onArea(area -> ui.areasWindow.loadArea(area)));
        quickMenuName = slot(Item.TAG, "wheel_name", onArea(area -> ui.areasWindow.editName(area)));
        quickMenuGroup = slot(Item.CHEST, "wheel_group", onArea(area -> ui.areasWindow.editGroup(area)));
        quickMenuDelete = slot(Item.LAVA, "button_delete", onArea(area -> ui.areasWindow.deleteFromMenu(area)));
        quickMenuHide = slot(Item.EYE, "button_hide", onArea(area -> {
            if (ui.areaEdits.changeArea(area, a -> a.withVisible(false))) ui.say("areas_hidden", 1);
        }));
        // The ring stays open, so a shape can be moved several layers.
        quickMenuLower = slot(Item.PISTON, "wheel_lower", () -> moveLayer(-1));
        quickMenuRaise = slot(Item.PISTON, "wheel_raise", () -> moveLayer(1));
        quickMenuColor = slot(Item.DYE, "wheel_color", onArea(area -> ui.areasWindow.editColor(area)));

        quickInfoSize = new SkinButton(SkinButton.Look.PLAIN, null, Component.empty(), b -> {
            Area area = zoneId == null ? null : menuArea();
            if (area == null) ui.selectionTip.copyMetric(Metric.AREA, ui.state.geometry(), ui.state.bounds());
            else
                ui.selectionTip.copyMetric(
                        area.geometry().closed() ? Metric.AREA : Metric.PERIMETER, area.geometry(), area.bounds());
        });
        wheelButtons.add(quickInfoSize);
        ui.widgets.add(quickInfoSize);
    }
}
