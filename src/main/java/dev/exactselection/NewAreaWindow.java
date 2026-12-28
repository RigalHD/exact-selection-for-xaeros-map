package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The window that names a new area or route and picks its look, which the map shows at once. */
final class NewAreaWindow extends UiPart {
    /** The window's height with the square and hue bar; without them it is this much lower. */
    private static final int HEIGHT = 295, WHEEL = 90, SLIDER_ROW = 27;

    SkinButton newAreaGroup;
    private SkinButton fullList, fullFile;
    private Dialog areaNameReturn = Dialog.AREAS;
    /** The ruler's route being named; null while the name window is for the selection. */
    PolylineGeometry routeToSave;

    private String newAreaGroupId;
    /** Style for the next saved area; kept between saves so a series of areas can share it. */
    int newAreaColor = AreaPalette.DEFAULT;

    int newAreaOpacity = 25;
    private boolean sliding;

    final Window window = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            if (full()) return 24 + Skin.stateButtonY(0, 2) + 28;
            int full = fullHeight();
            return ui.screen.height - 8 >= full ? full : full - WHEEL;
        }

        @Override
        String title() {
            return routeToSave != null ? "route_new_title" : "area_new_title";
        }

        @Override
        Dialog returnTo() {
            return areaNameReturn;
        }

        @Override
        void show() {
            if (full()) {
                ui.show(true, fullList, fullFile);
                return;
            }
            ui.show(true, ui.field(DialogField.NEW_AREA), newAreaGroup, ui.modalApply, ui.modalCancel);
        }

        @Override
        void layout(Rect r, int buttonY) {
            int x = r.x(), y = r.y();
            if (full()) {
                Skin.stateButtons(ui.mc.font, r, Skin.stateButtonY(y + 24, 2), fullList, fullFile);
                return;
            }
            place(ui.field(DialogField.NEW_AREA), x + 36, y + 30, 190, 18);
            place(newAreaGroup, x + 8, y + 54, 218, 18);
            boolean wheel = r.height() == fullHeight();
            // Its code row is 98 below its corner: at 214 with the square above it, at 124 without.
            // Not under its own popup, which would turn back into the picker inside the window.
            if (!ui.colorPick.isOpen())
                ui.colorPick.inside(x + 2, y + (wheel ? 116 : 26), wheel, newAreaColor, color -> newAreaColor = color);
            ui.colorPick.layout();
            int bottom = y + r.height() - 29;
            place(ui.modalApply, x + 8, bottom, 145, 20);
            place(ui.modalCancel, x + 156, bottom, 70, 20);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            int x = r.x(), y = r.y();
            if (full()) {
                List<String> text = List.of(
                        ui.tr("full_text_1").getString(), ui.tr("full_text_2").getString());
                Skin.state(g, ui.mc.font, r, y + 24, Item.CHEST, ui.tr("full_title"), text);
                return;
            }
            Item.ANVIL.draw(g, x + 6, y + 27, 24, Item.BANNER_COLOR, 1);
            ui.colorPick.renderDyes(g, x + 8, y + 79, previewColor());
            // The popup draws itself on top of everything.
            if (!ui.colorPick.isOpen()) ui.colorPick.render(g);
            if (routeToSave != null) return;
            Rect track = sliderTrack(r);
            g.text(
                    ui.mc.font,
                    Skin.fit(ui.mc.font, ui.tr("fill").getString(), 46),
                    x + 8,
                    track.y() + 3,
                    Skin.TEXT,
                    true);
            Skin.slider(
                    g,
                    track.x(),
                    track.y(),
                    track.width(),
                    track.height(),
                    newAreaOpacity / 100.0,
                    previewColor(),
                    sliding);
            String value = newAreaOpacity + "%";
            g.text(ui.mc.font, value, x + 226 - ui.mc.font.width(value), track.y() + 3, Skin.TITLE, true);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            EditBox code = ui.field(DialogField.HEX);
            // A red frame marks text that is not a color yet; the map keeps the last valid one.
            String typed = code.getValue().trim();
            if (!ui.colorPick.isOpen() && code.visible && !typed.isEmpty() && AreaPalette.parse(typed) < 0)
                g.outline(code.getX(), code.getY(), code.getWidth(), code.getHeight(), Skin.RED);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            if (full()) return;
            // The name keeps the focus, so typing and Enter go on working after a click elsewhere in the window.
            ui.focus(ui.field(DialogField.NEW_AREA));
            double x = event.x(), y = event.y();
            int dye = ColorPick.dyeAt(r.x() + 8, r.y() + 79, x, y);
            if (dye >= 0) {
                newAreaColor = dye;
                ui.colorPick.show(dye);
                return;
            }
            if (ui.colorPick.press(x, y)) return;
            Rect track = sliderTrack(r);
            if (routeToSave == null
                    && new Rect(track.x() - 4, track.y() - 2, track.width() + 8, track.height() + 4).contains(x, y)) {
                sliding = true;
                slide(x);
            }
        }

        @Override
        void drag(double x, double y) {
            if (sliding) slide(x);
        }

        @Override
        void release(double x, double y) {
            sliding = false;
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            Rect track = sliderTrack(r);
            if (!full() && routeToSave == null && y >= track.y() - 2 && y < track.bottom() + 2)
                newAreaOpacity = Math.max(0, Math.min(100, newAreaOpacity + step * 5));
        }

        @Override
        boolean key(KeyEvent event) {
            boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
            // In a field Enter is the field's; with the focus nowhere it saves all the same.
            if (!enter || ui.screen.getFocused() instanceof EditBox) return false;
            if (ui.modalApply.active) saveArea();
            return true;
        }
    };

    NewAreaWindow(ExactSelectionController ui) {
        super(ui);
    }

    /** Whether this dimension holds as many areas as it can: the window then says so instead of asking for a name. */
    boolean full() {
        return ui.areas().size() >= SavedAreaStore.MAX_AREAS;
    }

    private int fullHeight() {
        return routeToSave != null ? HEIGHT - SLIDER_ROW : HEIGHT;
    }

    private Rect sliderTrack(Rect r) {
        return new Rect(r.x() + 56, r.y() + r.height() - 56, 146, 14);
    }

    private void slide(double x) {
        Rect track = sliderTrack(ui.windows.dialogRect());
        int value = (int) Math.round((x - track.x() - 4) / (track.width() - 8) * 100);
        newAreaOpacity = Math.max(0, Math.min(100, value));
    }

    /** The color the map shows while naming: the popup's own while it is open. */
    int previewColor() {
        return ui.colorPick.isOpen() ? ui.colorPick.color() : newAreaColor;
    }

    void renderPreview(GuiGraphicsExtractor g, MapBridge.Frame frame, List<MapOverlays.MapLabel> mapLabels) {
        SelectionBounds b = ui.state.bounds();
        AreaGeometry geometry = routeToSave != null
                ? routeToSave
                : ui.state.geometry() != null ? ui.state.geometry() : b == null ? null : new RectangleGeometry(b);
        if (geometry == null) return;
        String name = ui.field(DialogField.NEW_AREA).getValue().trim();
        ui.mapOverlays.renderPreview(g, frame, geometry, name, previewColor(), newAreaOpacity, mapLabels);
    }

    void useColor(int color) {
        newAreaColor = color;
    }

    /** Opens the name window for the selection; Cancel leads to {@code returnTo}. */
    void openAreaNameDialog(Dialog returnTo) {
        areaNameReturn = returnTo;
        openAreaNameDialog();
    }

    void openAreaNameDialog() {
        if (ui.state.phase() != SelectionState.Phase.SELECTED || ui.loadFailed) return;
        routeToSave = null;
        showNameDialog("area_default_name");
    }

    void openRouteNameDialog(PolylineGeometry route) {
        if (ui.loadFailed) return;
        routeToSave = route;
        areaNameReturn = Dialog.NONE;
        showNameDialog("route_default_name");
    }

    private void showNameDialog(String defaultNameKey) {
        ui.colorPick.close();
        ui.dialog = Dialog.AREA_NAME;
        newAreaGroupId = null;
        sliding = false;
        ui.setDialogValue(DialogField.NEW_AREA, defaultName(defaultNameKey));
        ui.message = "";
        // The default name comes selected: typing replaces it, Enter keeps it.
        EditBox name = ui.field(DialogField.NEW_AREA);
        if (full()) {
            ui.focus(null);
            return;
        }
        ui.focus(name);
        name.moveCursorToEnd(false);
        name.setHighlightPos(0);
    }

    /** The first free numbered name; counting the areas alone repeats a name after a deletion. */
    private String defaultName(String key) {
        List<Area> areas = ui.areas();
        String name = "";
        for (int n = areas.size() + 1; n <= 2 * areas.size() + 1; n++) {
            name = ui.tr(key, n).getString();
            String candidate = name;
            if (areas.stream().noneMatch(a -> a.name().equals(candidate))) break;
        }
        return name;
    }

    void saveArea() {
        boolean route = routeToSave != null;
        SelectionBounds b = ui.state.bounds();
        if (!route && (b == null || ui.state.phase() != SelectionState.Phase.SELECTED)) return;
        ui.areaEdits.flushDraft();
        String name = ui.field(DialogField.NEW_AREA).getValue().trim();
        if (name.isEmpty()) name = defaultName(route ? "route_default_name" : "area_default_name");
        AreaGeometry geometry =
                route ? routeToSave : ui.state.geometry() == null ? new RectangleGeometry(b) : ui.state.geometry();
        Area area = SavedAreaStore.create(
                name,
                geometry,
                newAreaColor,
                newAreaOpacity,
                ui.groupsWindow.findGroup(newAreaGroupId) == null ? null : newAreaGroupId);
        List<Area> areas = new ArrayList<>(ui.areas());
        areas.add(area);
        if (!ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, ui.groups()), "area_save")) return;
        ui.tutorial.saved(area);
        ui.colorPick.close();
        ui.colorPick.remember(newAreaColor);
        ui.areasWindow.checkOnly(area);
        ui.setDialogValue(DialogField.AREA_NAME, area.name());
        ui.dialog = areaNameReturn;
        if (ui.dialog == Dialog.AREAS) ui.areasWindow.scrollTo(area);
        // The saved shape now lives in the list; clearing it (its own undo step) frees the map for the next area.
        // The style of the area just saved is the one the next area starts with, also after a restart.
        ui.uiState.newAreaColor = newAreaColor;
        ui.uiState.newAreaOpacity = newAreaOpacity;
        ui.uiState.save();
        if (route) ui.rulerTool.clearRuler();
        else ui.reset();
        if (ui.dialog == Dialog.BRUSH) ui.brushTool.reset();
        routeToSave = null;
        ui.message = "";
        ui.toasts.show(
                Item.EMERALD,
                ui.tr(route ? "toast_route_saved" : "toast_area_saved"),
                Component.literal(name),
                null,
                null);
        ui.focus(null);
    }

    private void openGroups() {
        List<Dropdown.Choice> choices = new ArrayList<>();
        int current = -1;
        for (Group group : ui.groups()) {
            if (group.id().equals(newAreaGroupId)) current = choices.size();
            choices.add(new Dropdown.Choice(
                    GroupsWindow.icon(group), Component.literal(group.name()), () -> newAreaGroupId = group.id()));
        }
        if (current < 0) current = choices.size();
        choices.add(new Dropdown.Choice(Item.PAPER, ui.tr("group_none"), () -> newAreaGroupId = null));
        ui.dropdown.open(
                new Rect(newAreaGroup.getX(), newAreaGroup.getY(), newAreaGroup.getWidth(), newAreaGroup.getHeight()),
                choices,
                current);
    }

    void createNewAreaWidgets() {
        ui.field(DialogField.HEX).setResponder(value -> {
            if (ui.syncing) return;
            // The new-area window takes a typed color as soon as it is complete.
            int color = AreaPalette.parse(value);
            if (ui.dialog == Dialog.AREA_NAME && color >= 0) useColor(color);
            ui.colorPick.typed(value);
        });
        newAreaGroup = ui.add(
                new SkinButton(SkinButton.Look.DROPDOWN, Item.PAPER, ui.tr("group_none"), button -> openGroups()));
        fullList = ui.add(SkinButton.of(
                Skin.Kind.PRIMARY, Item.MAP, ui.tr("full_to_list"), button -> ui.windows.openDialog(Dialog.AREAS)));
        fullFile = ui.add(SkinButton.of(
                Skin.Kind.NORMAL, Item.PAPER, ui.tr("button_to_file"), button -> ui.transferWindow.exportAreaFile()));
    }

    void updateNewAreaWidgets() {
        Group group = ui.groupsWindow.findGroup(newAreaGroupId);
        newAreaGroup.item = group == null ? Item.PAPER : GroupsWindow.icon(group);
        newAreaGroup.setMessage(group == null ? ui.tr("group_none") : Component.literal(group.name()));
    }
}
