package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.SelectionTip.formatLength;
import static dev.exactselection.SelectionTip.formatNumber;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SelectionTip.Metric;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The actions of a selection or a saved area, as a list beside the pointer. */
final class ActionMenu extends UiPart {
    private static final int ROW = 20, HEAD = 18, PAD = 3, GAP = 7, NARROWEST = 170, SWATCH = 18;
    /** The colors offered in the menu; the Areas window has the rest. */
    private static final int[] DYES = {0xFF5555, 0xFF8A3D, 0xFFCF62, 0x7CE38B, 0x59E3CE, 0x63A8FF, 0xB78BFF, 0xFF6BB5};

    private static final int LINE = 0xFF5E5E69;

    SkinButton menuSave, menuPlace, menuPicture, menuWaypoints, menuCenter, menuClear;
    SkinButton menuBorders, menuName, menuGroup, menuHide, menuRaise, menuLower, menuDelete, menuOwnColor;
    /** The number in the title; a click copies it. */
    SkinButton menuSize;
    /** A color that is not offered comes first, so there is one swatch more than the offered. */
    final List<SkinButton> menuDyes = new ArrayList<>();

    boolean open;
    /** Where the menu lies while it is open. */
    Rect rect;

    private final List<SkinButton> buttons = new ArrayList<>();
    /** The saved area the menu opened on; null when it opened on the selection. */
    private String areaId;

    /** Whether the menu's area can go up or down a layer, and for which areas and which of them that was found. */
    private boolean raises, lowers;

    private SavedAreaStore.State layersOf;
    private String layersFor;

    private int atX, atY;
    /** Whether it stands in the middle of the screen, having been opened from the search. */
    private boolean centred;
    /** The highlighted row among {@link #rows()}; -1 for none. */
    private int picked;

    private double seenX, seenY;
    private String title = "", size = "";
    private int titleColor;
    /** Where the lines between the parts and the layer row stand; -1 while there is none. */
    private int lineY, layerY;

    ActionMenu(ExactSelectionController ui) {
        super(ui);
    }

    void close() {
        open = false;
        for (SkinButton button : buttons) button.visible = false;
    }

    /** The saved area the menu acts on: the one it opened on, or the territory being edited. */
    Area menuArea() {
        return areaId != null ? ui.areasWindow.area(areaId) : ui.areasWindow.editedArea();
    }

    /** The saved area whose name the open menu shows, or null. */
    String namedArea() {
        return open ? areaId : null;
    }

    /** Opens at the point when the finished selection or a saved area is there, with nothing else going on. */
    boolean openAt(MapBridge.Frame frame, double x, double y) {
        if (frame == null || ui.dialog != Dialog.NONE || ui.gesture != null || !ui.polygonTool.draft.isEmpty())
            return false;
        boolean inside = ui.insideBounds(frame, x, y);
        Area under = inside ? null : ui.areasWindow.areaAt(frame, x, y);
        if (!inside && under == null) return false;
        show(under == null ? null : under.id(), (int) x, (int) y, false);
        return true;
    }

    /** Opens for an area found elsewhere, in the middle of the screen, where the map has just put it. */
    void openFor(Area area) {
        show(area.id(), 0, 0, true);
    }

    private void show(String area, int x, int y, boolean middle) {
        areaId = area;
        atX = x;
        atY = y;
        centred = middle;
        picked = -1;
        seenX = ui.lastMouseX;
        seenY = ui.lastMouseY;
        open = true;
    }

    /** A press while the menu is open: on a row it does its action, beside the menu it closes it. */
    void click(MouseButtonEvent event) {
        for (SkinButton button : buttons)
            if (button.visible && inside(button, event.x(), event.y())) {
                if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) use(button);
                return;
            }
        if (!rect.contains(event.x(), event.y())) close();
    }

    private static boolean inside(SkinButton button, double x, double y) {
        return new Rect(button.getX(), button.getY(), button.getWidth(), button.getHeight()).contains(x, y);
    }

    /** The keys that are the menu's own; false for one that goes on to the map. */
    boolean key(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) close();
        else if (key == InputConstants.KEY_UP) step(-1);
        else if (key == InputConstants.KEY_DOWN) step(1);
        else if (key == InputConstants.KEY_TAB) step((event.modifiers() & InputConstants.MOD_SHIFT) != 0 ? -1 : 1);
        else if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) enter();
        else if (key == InputConstants.KEY_F2 && areaId != null) use(menuName);
        else if (key == InputConstants.KEY_DELETE && areaId != null) use(menuDelete);
        else return false;
        return true;
    }

    /** The highlighted row, or else saving the selection. */
    private void enter() {
        List<SkinButton> rows = rows();
        if (picked >= 0 && picked < rows.size()) use(rows.get(picked));
        else if (ui.hotbar.canSave()) {
            close();
            ui.hotbar.quickSave();
        }
    }

    private void step(int direction) {
        List<SkinButton> rows = rows();
        int i = picked;
        for (int tries = 0; tries < rows.size(); tries++) {
            i = i < 0 && direction < 0 ? rows.size() - 1 : Math.floorMod(i + direction, rows.size());
            if (rows.get(i).active) {
                picked = i;
                return;
            }
        }
    }

    private void use(SkinButton button) {
        ui.updateVisibility();
        if (!button.visible || !button.active) return;
        button.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0));
        ui.updateVisibility();
    }

    /** The rows of one action each, from the top. */
    private List<SkinButton> rows() {
        return areaId == null
                ? List.of(menuSave, menuPlace, menuPicture, menuWaypoints, menuCenter, menuClear)
                : List.of(menuBorders, menuName, menuGroup, menuPicture, menuHide, menuDelete);
    }

    /** What the menu shows and allows; it runs after every event and every frame. */
    void update() {
        boolean finished = ui.state.phase() == SelectionState.Phase.SELECTED && ui.state.bounds() != null;
        if (open
                && (!ui.enabled()
                        || ui.dialog != Dialog.NONE
                        || ui.gesture != null
                        || (areaId == null ? !finished : menuArea() == null))) close();
        if (!open) return;
        if (areaId == null) describeSelection();
        else describeArea(menuArea());
        arrange();
    }

    private void describeSelection() {
        boolean polygon = ui.state.geometry() instanceof PolygonGeometry;
        SelectionBounds b = ui.state.bounds();
        title = ui.tr(polygon ? "menu_contour" : "menu_selection").getString();
        titleColor = Skin.TITLE;
        size = polygon
                ? blocks(
                        ui.state.geometry().area(),
                        formatNumber(ui.state.geometry().area()))
                : shown(Long.toString(b.width())) + " × " + shown(Long.toString(b.length()));
        boolean editing = ui.areasWindow.editedArea() != null;
        menuSave.setMessage(ui.tr(editing ? "menu_update" : "menu_save"));
        allow(menuSave, ui.hotbar.canSave(), ui.loadFailed ? ui.loadFailedKey() : "menu_unchanged");
        menuSave.digit = "Enter";
        allow(menuPlace, !ui.holding(), null);
        menuPicture.digit = "6";
        allow(menuPicture, ui.mapExport.canExportSelection(), "shot_running");
        int inside = ui.selected == null ? 0 : ui.selected.points().size();
        menuWaypoints.setMessage(ui.tr("menu_waypoints", inside));
        allow(menuWaypoints, ui.waypoints != null, "minimap_missing");
        allow(menuCenter, ui.waypoints != null, "minimap_missing");
        allow(menuClear, true, null);
    }

    private void describeArea(Area area) {
        boolean closed = area.geometry().closed(), writable = !ui.loadFailed;
        title = area.name();
        titleColor = Skin.readable(area.color() & 0xFFFFFF);
        double value = closed ? area.geometry().area() : area.geometry().perimeter();
        size = blocks(value, closed ? formatNumber(value) : formatLength(value));
        allow(menuBorders, closed && writable, closed ? ui.loadFailedKey() : "menu_route_borders");
        for (SkinButton button : List.of(menuName, menuGroup, menuHide, menuDelete, menuOwnColor))
            allow(button, writable, ui.loadFailedKey());
        menuName.digit = "F2";
        menuDelete.digit = "Del";
        Group group = ui.groupsWindow.findGroup(area.groupId());
        menuGroup.setMessage(group == null ? ui.tr("menu_no_group") : ui.tr("menu_group", group.name()));
        menuPicture.digit = "";
        allow(
                menuPicture,
                closed && writable && !ui.mapExport.exportRunning,
                !closed ? "menu_route_picture" : writable ? "shot_running" : ui.loadFailedKey());
        // Comparing shapes takes milliseconds, so the answers are kept until the areas change.
        if (layersOf != ui.areaStore.state() || !area.id().equals(layersFor)) {
            layersOf = ui.areaStore.state();
            layersFor = area.id();
            raises = ui.areaEdits.nextLayer(area, 1) >= 0;
            lowers = ui.areaEdits.nextLayer(area, -1) >= 0;
        }
        allow(menuRaise, writable && raises, "menu_top_layer");
        allow(menuLower, writable && lowers, "menu_bottom_layer");
    }

    private String blocks(double value, String written) {
        // A fraction takes the form that 2 does.
        long count = value == Math.rint(value) ? (long) value : 2;
        return ui.counted(count, shown(written), "blocks_one", "blocks_few", "blocks_many")
                .getString();
    }

    /** A row that cannot be used is grey and says why under the pointer. */
    private void allow(SkinButton button, boolean allowed, String reason) {
        button.active = allowed;
        ui.tip(button, allowed || reason == null ? null : ui.tr(reason));
    }

    /** The colors of the row: an own one, when the area has it, then the offered ones. */
    private List<Integer> colors(Area area) {
        int current = area.color() & 0xFFFFFF;
        List<Integer> colors = new ArrayList<>();
        for (int dye : DYES) colors.add(dye);
        if (!colors.contains(current)) colors.add(0, current);
        return colors;
    }

    private void arrange() {
        Font font = ui.mc.font;
        Area area = areaId == null ? null : menuArea();
        List<SkinButton> rows = rows();
        int width = NARROWEST;
        for (SkinButton row : rows) width = Math.max(width, row.fittingWidth(font) + 2 * PAD);
        width = Math.max(width, Math.min(120, font.width(title)) + font.width(size) + 30);
        List<Integer> colors = area == null ? List.of() : colors(area);
        if (area != null) width = Math.max(width, (colors.size() + 1) * SWATCH + 2 * PAD + 4);
        width = Math.min(width, ui.screen.width - 8);
        // Six rows, the line before the last and, for an area, its colors and its layer.
        int height = HEAD + rows.size() * ROW + GAP + (area == null ? 0 : SWATCH + 4 + ROW) + 2 * PAD;
        rect = position(width, height);

        int x = rect.x() + PAD, y = rect.y() + PAD;
        int number = font.width(size);
        place(menuSize, rect.right() - 10 - number, y + 2, number + 4, 12);
        menuSize.visible = true;
        y += HEAD;
        layerY = -1;
        for (int i = 0; i < rows.size(); i++) {
            SkinButton row = rows.get(i);
            // The last row, which removes, stands apart.
            if (i == rows.size() - 1) {
                if (area != null) {
                    layerY = y;
                    int raise = menuRaise.fittingWidth(font), lower = menuLower.fittingWidth(font);
                    place(menuLower, rect.right() - PAD - 2 - lower, y + 1, lower, 18);
                    place(menuRaise, rect.right() - PAD - 4 - lower - raise, y + 1, raise, 18);
                    menuRaise.visible = menuLower.visible = true;
                    y += ROW;
                }
                lineY = y + GAP / 2;
                y += GAP;
            }
            place(row, x, y, width - 2 * PAD, ROW);
            row.visible = true;
            y += ROW;
            // The colors stand under the group.
            if (area != null && row == menuGroup) {
                int current = area.color() & 0xFFFFFF;
                for (int c = 0; c < colors.size(); c++) {
                    SkinButton dye = menuDyes.get(c);
                    dye.itemColor = colors.get(c);
                    dye.on = colors.get(c) == current;
                    dye.active = !ui.loadFailed;
                    place(dye, x + 2 + c * SWATCH, y + 2, SWATCH, SWATCH);
                    dye.visible = true;
                }
                place(menuOwnColor, x + 2 + colors.size() * SWATCH, y + 2, SWATCH, SWATCH);
                menuOwnColor.visible = true;
                y += SWATCH + 4;
            }
        }
        highlight(rows);
    }

    /** The row under a pointer that has moved, or the one the arrows chose. */
    private void highlight(List<SkinButton> rows) {
        if (ui.lastMouseX != seenX || ui.lastMouseY != seenY) {
            seenX = ui.lastMouseX;
            seenY = ui.lastMouseY;
            picked = -1;
            for (int i = 0; i < rows.size(); i++)
                if (rows.get(i).active && inside(rows.get(i), seenX, seenY)) picked = i;
        }
        for (int i = 0; i < rows.size(); i++) rows.get(i).on = i == picked;
    }

    /** Right of and under the pointer; the other way where the screen ends, and always wholly on it. */
    private Rect position(int width, int height) {
        int w = ui.screen.width, h = ui.screen.height;
        int x = centred ? (w - width) / 2 : atX + 2 + width <= w - 4 ? atX + 2 : atX - 2 - width;
        int y = centred ? (h - height) / 2 : atY + 2 + height <= h - 4 ? atY + 2 : atY - 2 - height;
        return new Rect(
                Math.max(4, Math.min(x, w - 4 - width)), Math.max(4, Math.min(y, h - 4 - height)), width, height);
    }

    /** Its widgets, which the screen leaves for the menu to draw over everything else on the map. */
    boolean owns(Object widget) {
        return open && buttons.contains(widget);
    }

    void render(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (!open) return;
        Font font = ui.mc.font;
        g.nextStratum();
        Skin.window(g, rect.x(), rect.y(), rect.width(), rect.height());
        int y = rect.y() + PAD + 4, numberAt = rect.right() - 8 - font.width(size);
        g.text(font, Skin.fit(font, title, numberAt - rect.x() - 16), rect.x() + 8, y, titleColor, true);
        g.text(font, size, numberAt, y, menuSize.isHovered() ? Skin.TITLE : Skin.MUTED, true);
        g.fill(rect.x() + 8, lineY, rect.right() - 8, lineY + 1, LINE);
        if (layerY >= 0) {
            Item.PISTON.draw(g, rect.x() + PAD + 4, layerY + 2);
            g.text(font, ui.tr("menu_layer"), rect.x() + PAD + 24, layerY + 6, Skin.TEXT, true);
        }
        for (SkinButton button : buttons)
            if (button.visible) ExactSelectionController.draw(button, g, mouseX, mouseY, delta);
    }

    private SkinButton add(SkinButton button) {
        buttons.add(button);
        ui.widgets.add(button);
        return button;
    }

    private SkinButton row(Item item, String key, Runnable action) {
        return add(new SkinButton(SkinButton.Look.ROW, item, ui.tr(key), b -> action.run()));
    }

    /** An action on the area the menu opened on, which closes the menu first. */
    private Runnable onArea(java.util.function.Consumer<Area> action) {
        return () -> {
            Area area = menuArea();
            close();
            if (area != null) action.accept(area);
        };
    }

    /** An action on the selection, which closes the menu first. */
    private Runnable closing(Runnable action) {
        return () -> {
            close();
            action.run();
        };
    }

    private void moveLayer(int direction) {
        Area area = menuArea();
        if (area != null) ui.areaEdits.moveLayer(area, direction);
    }

    /** Paints at once; the menu stays for another try. */
    private void paint(int index) {
        Area area = menuArea();
        if (area == null) return;
        int color = menuDyes.get(index).itemColor;
        if (color != (area.color() & 0xFFFFFF)) ui.areaEdits.changeArea(area, a -> a.withColor(color));
    }

    void createMenuWidgets() {
        buttons.clear();
        menuDyes.clear();
        menuSave = row(Item.EMERALD, "menu_save", closing(() -> ui.hotbar.quickSave()));
        menuPlace = row(Item.ANVIL, "exact_title", closing(() -> ui.exactNumbers.open(DialogField.WIDTH)));
        menuPicture = row(Item.PAINT, "tool_picture", () -> {
            Area area = areaId == null ? null : menuArea();
            close();
            if (area == null) ui.mapExport.exportFromHotbar();
            else ui.mapExport.exportArea(area, Dialog.NONE);
        });
        menuWaypoints = row(Item.BANNER, "menu_waypoints", closing(() -> ui.waypointsWindow.openWaypointsInside()));
        menuCenter = row(Item.COMPASS, "menu_center", closing(() -> ui.exactNumbers.createCenterWaypoint()));
        menuClear = row(Item.LAVA, "menu_clear", closing(ui::reset));

        menuBorders = row(Item.FEATHER, "menu_borders", onArea(area -> ui.areasWindow.loadArea(area)));
        menuName = row(Item.TAG, "menu_rename", onArea(area -> ui.areasWindow.editName(area)));
        menuGroup = row(Item.CHEST, "menu_no_group", onArea(area -> ui.areasWindow.editGroup(area)));
        menuHide = row(Item.EYE, "menu_hide", onArea(area -> {
            if (ui.areaEdits.changeArea(area, a -> a.withVisible(false))) ui.say("areas_hidden", 1);
        }));
        menuDelete = row(Item.LAVA, "button_delete", onArea(area -> ui.areasWindow.deleteFromMap(Set.of(area.id()))));
        menuDelete.kind = Skin.Kind.DANGER;
        for (int i = 0; i <= DYES.length; i++) {
            int index = i;
            menuDyes.add(add(new SkinButton(SkinButton.Look.SLOT, Item.DYE, Component.empty(), b -> paint(index))));
        }
        menuOwnColor = add(SkinButton.of(Skin.Kind.NORMAL, null, Component.literal("…"), button -> {
            Area area = menuArea();
            close();
            if (area != null) ui.areasWindow.editColor(area);
        }));
        // The menu stays open, so a shape can be moved several layers.
        menuRaise = add(SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("menu_raise"), button -> moveLayer(1)));
        menuLower = add(SkinButton.of(Skin.Kind.NORMAL, null, ui.tr("menu_lower"), button -> moveLayer(-1)));

        menuSize = add(new SkinButton(SkinButton.Look.PLAIN, null, Component.empty(), b -> {
            Area area = areaId == null ? null : menuArea();
            if (area == null) ui.selectionTip.copyMetric(Metric.AREA, ui.state.geometry(), ui.state.bounds());
            else
                ui.selectionTip.copyMetric(
                        area.geometry().closed() ? Metric.AREA : Metric.PERIMETER, area.geometry(), area.bounds());
        }));
    }
}
