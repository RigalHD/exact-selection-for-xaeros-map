package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.ModLog.LOG;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/** The waypoint window: filters and a list of waypoints, and recoloring, renaming, hiding and deleting them. */
final class WaypointsWindow extends UiPart {
    /** Where the list starts, its row, how many rows it shows, and what stands under it. */
    private static final int LIST_TOP = 52, ROW = 20, FEWEST_ROWS = 3, MOST_ROWS = 10, FOOT = 92;
    /** Xaero's sixteen colors in two rows. */
    private static final int DYE_COLUMNS = 8, DYE_WIDTH = 27;

    private SkinButton scopeSelection, scopeAll, pointVisibility, pointColor;
    SkinButton pointRename, pointHide, pointDelete;
    private boolean pointsInSelection;
    /** The name field stands in place of the buttons. */
    boolean renaming;

    WaypointAccess.Snapshot pending;
    int modalScroll;
    final Set<Object> chosenPoints = new HashSet<>();
    /** The last plainly clicked row, where a Shift range starts. */
    private Object anchorPoint;
    /** How many waypoints the whole set has, counted when the list is made. */
    private int allCount;

    /** Which waypoints the list shows by their own switch in Xaero's list. */
    enum VisibilityFilter {
        ALL("filter_any"),
        VISIBLE("filter_shown"),
        HIDDEN("filter_disabled");

        final String label;

        VisibilityFilter(String label) {
            this.label = label;
        }

        boolean shows(WaypointAccess.Point point) {
            return this == ALL || (this == HIDDEN) == point.disabled();
        }
    }

    VisibilityFilter visibilityFilter = VisibilityFilter.ALL;
    int colorFilter = -1;
    /** The waypoint list scrollbar follows the pointer while the left button stays down. */
    boolean scrollbarDragging;

    final Window window = new Window() {
        @Override
        int width() {
            return Windows.DOCKED_WIDTH;
        }

        @Override
        int height() {
            return LIST_TOP + rows() * ROW + FOOT;
        }

        @Override
        String title() {
            return "tool_waypoints";
        }

        @Override
        boolean titleOnLeft() {
            return true;
        }

        @Override
        void show() {
            ui.show(true, ui.field(DialogField.POINT_SEARCH), pointVisibility, pointColor, scopeSelection, scopeAll);
            ui.show(renaming, ui.field(DialogField.RENAME));
            ui.show(!renaming, pointRename, pointHide, pointDelete);
        }

        @Override
        void layout(Rect r, int buttonY) {
            if (pending != null)
                modalScroll = Math.min(modalScroll, Math.max(0, filteredPoints().size() - rows()));
            layoutWaypoints(r);
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderWaypoints(g, r);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            // The magnifying glass lies inside the search field's frame, so it is drawn after the widgets.
            Item.SPY.draw(g, r.x() + 10, r.y() + 35, 8, 0, 1);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            clickWaypoints(event, r);
        }

        @Override
        boolean key(KeyEvent event) {
            return waypointKey(event);
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            if (pending != null)
                modalScroll =
                        InputRouter.scrolled(modalScroll, step, filteredPoints().size(), rows());
        }
    };

    WaypointsWindow(ExactSelectionController ui) {
        super(ui);
    }

    void endScrollbarDrag() {
        scrollbarDragging = false;
    }

    /** The waypoint list closes; its snapshot of the set is dropped. */
    void dropPending() {
        pending = null;
    }

    /** The last filtered list and what it was made from; the list is asked for several times a frame. */
    private List<WaypointAccess.Point> filtered = List.of();

    private WaypointAccess.Snapshot filteredFrom;
    private String filteredBy = "";

    List<WaypointAccess.Point> filteredPoints() {
        if (pending == null) return List.of();
        String query = ui.field(DialogField.POINT_SEARCH).getValue().trim().toLowerCase(Locale.ROOT);
        String by = query + "\n" + visibilityFilter + "\n" + colorFilter;
        if (pending == filteredFrom && by.equals(filteredBy)) return filtered;
        filteredFrom = pending;
        filteredBy = by;
        return filtered = pending.points().stream()
                .filter(WaypointAccess.Point::editable)
                .filter(p ->
                        query.isEmpty() || p.name().toLowerCase(Locale.ROOT).contains(query))
                .filter(visibilityFilter::shows)
                .filter(p -> colorFilter < 0 || p.color() == colorFilter)
                .toList();
    }

    List<WaypointAccess.Point> filteredChosenPoints() {
        return filteredPoints().stream()
                .filter(p -> chosenPoints.contains(p.identity()))
                .toList();
    }

    private static int editable(WaypointAccess.Snapshot snapshot) {
        return snapshot == null
                ? 0
                : (int) snapshot.points().stream()
                        .filter(WaypointAccess.Point::editable)
                        .count();
    }

    /** How many rows the list shows: those of its scope, as far as the screen allows; a filter keeps the height. */
    int rows() {
        int fit = (ui.screen.height - 4 - 35 - LIST_TOP - FOOT) / ROW;
        return Math.max(FEWEST_ROWS, Math.min(Math.min(MOST_ROWS, fit), editable(pending)));
    }

    /** The row of the waypoint at {@code index} of {@link #filteredPoints()}; null while it is scrolled out. */
    Rect rowRect(int index) {
        int shown = index - modalScroll;
        if (ui.dialog != Dialog.WAYPOINTS || shown < 0 || shown >= rows()) return null;
        Rect r = ui.windows.dialogRect();
        int width = filteredPoints().size() > rows() ? 205 : 218;
        return new Rect(r.x() + 8, r.y() + LIST_TOP + shown * ROW, width, ROW - 1);
    }

    private int listBottom(Rect r) {
        return r.y() + LIST_TOP + rows() * ROW;
    }

    /** The slot of Xaero's color {@code index}. */
    Rect dyeRect(int index) {
        Rect r = ui.windows.dialogRect();
        return new Rect(
                r.x() + 9 + index % DYE_COLUMNS * DYE_WIDTH,
                listBottom(r) + 21 + index / DYE_COLUMNS * Skin.SLOT,
                DYE_WIDTH,
                Skin.SLOT);
    }

    private Rect scrollTrack(Rect r) {
        return new Rect(r.right() - 18, r.y() + LIST_TOP, 10, rows() * ROW - 1);
    }

    private void layoutWaypoints(Rect r) {
        Font font = ui.mc.font;
        int right = r.right() - 8;
        // Both stay beside the title, however long their words are.
        int room = r.width() - 24 - font.width(ui.tr("tool_waypoints"));
        int all = Math.min(70, scopeAll.fittingWidth(font));
        int framed = Math.max(40, Math.min(scopeSelection.fittingWidth(font), room - all));
        place(scopeAll, right - all, r.y() + 7, all, 18);
        place(scopeSelection, right - all - framed, r.y() + 7, framed, 18);
        int color = Math.min(70, pointColor.fittingWidth(font));
        int shows = Math.min(80, pointVisibility.fittingWidth(font));
        place(pointColor, right - color, r.y() + 30, color, 18);
        place(pointVisibility, right - color - 4 - shows, r.y() + 30, shows, 18);
        // The search field's frame reaches left of the field, around the magnifying glass.
        place(ui.field(DialogField.POINT_SEARCH), r.x() + 18, r.y() + 30, r.width() - 30 - color - shows - 4, 18);
        int buttons = listBottom(r) + 64;
        place(pointRename, r.x() + 8, buttons, 70, 20);
        place(pointHide, r.x() + 82, buttons, 70, 20);
        place(pointDelete, r.x() + 156, buttons, 70, 20);
        place(ui.field(DialogField.RENAME), r.x() + 8, buttons + 1, r.width() - 16, 18);
    }

    private void renderWaypoints(GuiGraphicsExtractor g, Rect r) {
        if (pending == null) return;
        Font font = ui.mc.font;
        List<WaypointAccess.Point> points = filteredPoints();
        if (points.isEmpty()) {
            String none = ui.tr("points_none").getString();
            g.text(font, none, r.x() + (r.width() - font.width(none)) / 2, r.y() + LIST_TOP + 8, Skin.MUTED, true);
        }
        for (int i = modalScroll; i < points.size() && i < modalScroll + rows(); i++) {
            WaypointAccess.Point p = points.get(i);
            Rect row = rowRect(i);
            boolean chosen = chosenPoints.contains(p.identity());
            Skin.row(
                    g, row.x(), row.y(), row.width(), row.height(), chosen, row.contains(ui.lastMouseX, ui.lastMouseY));
            Skin.slot(g, row.x() + 1, row.y(), Skin.SLOT, Skin.SLOT, false);
            Item.BANNER.draw(
                    g, row.x() + 2, row.y() + 1, Item.SIZE, ui.waypoints.colorRgb(p.color()), p.disabled() ? .45f : 1);
            String at = shown(Integer.toString(p.x())) + ", " + shown(Integer.toString(p.z()));
            int atX = row.right() - 5 - font.width(at);
            g.text(font, at, atX, row.y() + 6, chosen ? Skin.CHOSEN_MUTED : Skin.MUTED, true);
            g.text(
                    font,
                    Skin.fit(font, p.name(), atX - 4 - (row.x() + 24)),
                    row.x() + 24,
                    row.y() + 6,
                    p.disabled() ? Skin.MUTED : chosen ? Skin.CHOSEN_TEXT : Skin.TEXT,
                    true);
        }
        if (points.size() > rows()) {
            Rect track = scrollTrack(r);
            Skin.scrollbar(
                    g,
                    track.x(),
                    track.y(),
                    track.height(),
                    rows() / (double) points.size(),
                    modalScroll / (double) (points.size() - rows()));
        }
        List<WaypointAccess.Point> chosen = filteredChosenPoints();
        int end = listBottom(r);
        Component count = ui.tr("chosen", chosen.size());
        g.text(font, count, r.x() + 8, end + 7, Skin.TEXT, true);
        String set = Skin.fit(
                font,
                ui.tr("points_set", Component.translatable(pending.setName())).getString(),
                r.width() - 24 - font.width(count));
        g.text(font, set, r.right() - 8 - font.width(set), end + 7, Skin.MUTED, true);
        int common =
                chosen.stream().mapToInt(WaypointAccess.Point::color).distinct().count() == 1
                        ? chosen.get(0).color()
                        : -1;
        for (int i = 0; i < WaypointAccess.COLOR_COUNT; i++) {
            Rect dye = dyeRect(i);
            Skin.slot(g, dye.x(), dye.y(), dye.width(), dye.height(), i == common);
            Item.DYE.draw(
                    g,
                    dye.x() + (dye.width() - Item.SIZE) / 2,
                    dye.y() + 1,
                    Item.SIZE,
                    ui.waypoints.colorRgb(i),
                    chosen.isEmpty() ? .45f : 1);
        }
    }

    private void clickWaypoints(MouseButtonEvent event, Rect r) {
        if (pending == null) return;
        if (renaming) {
            stopRenaming();
            return;
        }
        List<WaypointAccess.Point> points = filteredPoints();
        if (points.size() > rows() && scrollTrack(r).contains(event.x(), event.y())) {
            scrollbarDragging = true;
            dragWaypointScrollbar(event.y());
            return;
        }
        for (int i = modalScroll; i < points.size() && i < modalScroll + rows(); i++)
            if (rowRect(i).contains(event.x(), event.y())) {
                pick(points, i, event.modifiers());
                return;
            }
        for (int i = 0; i < WaypointAccess.COLOR_COUNT; i++)
            if (dyeRect(i).contains(event.x(), event.y())) {
                editPoints(null, i, null);
                return;
            }
    }

    /**
     * Like file managers and the areas list: a click chooses one row, Ctrl/Cmd toggles it, Shift chooses the range
     * from the last plainly clicked row, and both together add that range.
     */
    private void pick(List<WaypointAccess.Point> points, int index, int modifiers) {
        boolean toggle = (modifiers & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
        boolean range = (modifiers & InputConstants.MOD_SHIFT) != 0;
        Object identity = points.get(index).identity();
        int anchor = -1;
        for (int i = 0; i < points.size(); i++) if (points.get(i).identity() == anchorPoint) anchor = i;
        if (range && anchor >= 0) {
            if (!toggle) chosenPoints.clear();
            for (int i = Math.min(anchor, index); i <= Math.max(anchor, index); i++)
                chosenPoints.add(points.get(i).identity());
        } else {
            if (!toggle) chosenPoints.clear();
            if (!chosenPoints.remove(identity) || !toggle) chosenPoints.add(identity);
            anchorPoint = identity;
        }
        ui.focus(null);
    }

    private boolean waypointKey(KeyEvent event) {
        boolean enter = event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER;
        if (renaming) {
            if (enter) renamePoints();
            else if (event.key() == InputConstants.KEY_ESCAPE) stopRenaming();
            return enter || event.key() == InputConstants.KEY_ESCAPE;
        }
        boolean editing = ui.screen.getFocused() instanceof EditBox field && ui.widgets.contains(field);
        if (editing) return false;
        if (event.key() == InputConstants.KEY_DELETE) confirmPointDelete();
        else if (event.key() == InputConstants.KEY_F2) startRenaming();
        else if (event.key() == InputConstants.KEY_A
                && (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) {
            for (WaypointAccess.Point p : filteredPoints()) chosenPoints.add(p.identity());
        } else return false;
        return true;
    }

    /** Opens the name field over the buttons, with the name the chosen waypoints share. */
    void startRenaming() {
        List<WaypointAccess.Point> chosen = filteredChosenPoints();
        if (chosen.isEmpty()) return;
        renaming = true;
        boolean same =
                chosen.stream().map(WaypointAccess.Point::name).distinct().count() == 1;
        ui.setDialogValue(DialogField.RENAME, same ? chosen.get(0).name() : "");
        EditBox field = ui.field(DialogField.RENAME);
        field.visible = true;
        ui.focus(field);
        field.moveCursorToEnd(false);
        field.setHighlightPos(0);
    }

    private void stopRenaming() {
        renaming = false;
        ui.focus(null);
    }

    /** Scrolls so the thumb centre follows the pointer along the track. */
    void dragWaypointScrollbar(double mouseY) {
        int rows = rows(), total = filteredPoints().size();
        if (total <= rows) return;
        Rect track = scrollTrack(ui.windows.dialogRect());
        int size = Math.max(12, (int) Math.round((track.height() - 2) * rows / (double) total));
        double ratio = (mouseY - (track.y() + 1) - size / 2.0) / Math.max(1, track.height() - 2 - size);
        modalScroll = (int) Math.round(Math.max(0, Math.min(1, ratio)) * (total - rows));
    }

    private WaypointAccess.Snapshot scopeSnapshot() {
        return ui.waypoints == null
                ? null
                : pointsInSelection
                        ? ui.waypoints.select(ui.context, ui.state.geometry())
                        : ui.waypoints.all(ui.context);
    }

    void openWaypoints() {
        if (ui.waypoints == null) {
            ui.say("minimap_missing");
            return;
        }
        if (ui.holding() || !ui.polygonTool.draft.isEmpty() || ui.checkedFrame() == null || !ui.enabled()) return;
        pointsInSelection = ui.state.phase() == SelectionState.Phase.SELECTED;
        pending = ui.waypoints.captureSet(scopeSnapshot());
        if (pending == null) {
            ui.say("waypoints_unavailable");
            return;
        }
        allCount = editable(ui.waypoints.all(ui.context));
        modalScroll = 0;
        renaming = false;
        anchorPoint = null;
        chosenPoints.clear();
        if (pointsInSelection)
            for (WaypointAccess.Point p : pending.points()) if (p.editable()) chosenPoints.add(p.identity());
        ui.setDialogValue(DialogField.POINT_SEARCH, "");
        ui.setDialogValue(DialogField.RENAME, "");
        visibilityFilter = VisibilityFilter.ALL;
        colorFilter = -1;
        ui.dragging = false;
        ui.message = "";
        ui.dialog = Dialog.WAYPOINTS;
        ui.focus(null);
    }

    /** The frame's waypoints or the whole set; coming to the frame's chooses them all. */
    private void showScope(boolean inSelection) {
        if (inSelection == pointsInSelection || inSelection && ui.state.phase() != SelectionState.Phase.SELECTED)
            return;
        pointsInSelection = inSelection;
        renaming = false;
        refreshPending(inSelection);
    }

    private void refreshPending(boolean selectAll) {
        pending = ui.waypoints.captureSet(scopeSnapshot());
        allCount = editable(ui.waypoints.all(ui.context));
        Set<Object> existing = new HashSet<>();
        if (pending != null)
            for (WaypointAccess.Point p : pending.points()) if (p.editable()) existing.add(p.identity());
        chosenPoints.retainAll(existing);
        if (selectAll) chosenPoints.addAll(existing);
        modalScroll = 0;
    }

    boolean validatePointSnapshot() {
        if (ui.checkedFrame() == null || !ui.enabled() || ui.waypoints == null || pending == null) return false;
        WaypointAccess.Snapshot current = ui.waypoints.captureSet(scopeSnapshot());
        if (pending.equals(current)) return true;
        pending = current;
        Set<Object> existing = new HashSet<>();
        if (pending != null)
            for (WaypointAccess.Point p : pending.points()) if (p.editable()) existing.add(p.identity());
        chosenPoints.retainAll(existing);
        modalScroll = 0;
        ui.say("changed");
        ui.focus(null);
        return false;
    }

    void renamePoints() {
        String name = ui.field(DialogField.RENAME).getValue().trim();
        if (!name.isEmpty()) editPoints(name, null, null);
        stopRenaming();
    }

    /** Hides the chosen waypoints in Xaero, or shows them when all of them are hidden. */
    private void toggleHidden() {
        editPoints(null, null, filteredChosenPoints().stream().anyMatch(p -> !p.disabled()));
    }

    void editPoints(String name, Integer color, Boolean disabled) {
        if (!validatePointSnapshot()) return;
        List<WaypointAccess.Point> from = filteredChosenPoints();
        if (from.isEmpty()) return;
        List<WaypointAccess.Point> to = from.stream()
                .map(p -> p.with(name == null ? p.name() : name, color == null ? p.color() : color)
                        .withDisabled(disabled == null ? p.disabled() : disabled))
                .toList();
        WaypointAccess.Snapshot target = pending;
        try {
            ui.waypoints.edit(target, from, to);
            ui.history.recordApplied(new SelectionHistory.Action() {
                @Override
                public void undo() throws Exception {
                    ui.waypoints.edit(target, to, from);
                    followHistory();
                }

                @Override
                public void redo() throws Exception {
                    ui.waypoints.edit(target, from, to);
                    followHistory();
                }

                @Override
                public String label() {
                    return ui.tr("history_waypoint_edit", from.size()).getString();
                }
            });
            ui.say(disabled == null ? "waypoints_edited" : disabled ? "points_hidden" : "points_shown", from.size());
            refreshPending(false);
        } catch (Exception e) {
            ui.sayError("save_failed");
            LOG.error("Could not edit waypoints", e);
        }
        ui.focus(null);
        ui.updateSelection();
    }

    /** Deletes the chosen waypoints at once; the message that follows can undo it. */
    void confirmPointDelete() {
        if (!validatePointSnapshot()) return;
        List<WaypointAccess.Point> targets = filteredChosenPoints();
        if (targets.isEmpty()) return;
        WaypointAccess.Snapshot deletion = new WaypointAccess.Snapshot(
                pending.world(), pending.set(), pending.setName(), targets, pending.setPoints());
        int count = targets.size();
        try {
            ui.waypoints.delete(deletion);
            ui.history.recordApplied(new SelectionHistory.Action() {
                @Override
                public void undo() throws Exception {
                    ui.waypoints.restore(deletion);
                    followHistory();
                }

                @Override
                public void redo() throws Exception {
                    ui.waypoints.delete(deletion);
                    followHistory();
                }

                @Override
                public String label() {
                    return ui.tr("history_delete_waypoints", count).getString();
                }
            });
            ui.message = "";
            ui.toasts.deleted(count);
            refreshPending(false);
        } catch (Exception e) {
            LOG.error("Could not save waypoint deletion; restored in-memory set", e);
            ui.sayError("save_failed");
        }
        ui.focus(null);
        ui.updateSelection();
    }

    /** Undo and redo also work with this window open, and its list must show what they changed. */
    private void followHistory() {
        if (pending != null) refreshPending(false);
    }

    void updateWaypointWidgets() {
        if (ui.dialog != Dialog.WAYPOINTS) {
            renaming = false;
            return;
        }
        boolean selected = ui.state.phase() == SelectionState.Phase.SELECTED;
        scopeSelection.setMessage(ui.tr("points_framed", selected ? editable(ui.selected) : 0));
        scopeSelection.on = pointsInSelection;
        scopeSelection.active = selected;
        scopeAll.setMessage(ui.tr("points_all", allCount));
        scopeAll.on = !pointsInSelection;
        pointVisibility.setMessage(ui.tr(visibilityFilter.label));
        pointColor.setMessage(ui.tr("filter_by_color"));
        // The chosen color lies on the button as its dye.
        pointColor.item = colorFilter < 0 ? null : Item.DYE;
        if (colorFilter >= 0 && ui.waypoints != null) pointColor.itemColor = ui.waypoints.colorRgb(colorFilter);
        List<WaypointAccess.Point> chosen = filteredChosenPoints();
        pointRename.active = !chosen.isEmpty();
        pointDelete.active = !chosen.isEmpty();
        pointHide.active = !chosen.isEmpty();
        boolean hide = chosen.isEmpty() || chosen.stream().anyMatch(p -> !p.disabled());
        pointHide.setMessage(ui.tr(hide ? "button_hide" : "button_show"));
        pointHide.item = hide ? Item.EYE : Item.EYEOFF;
    }

    private void openShows() {
        List<Dropdown.Choice> choices = new ArrayList<>();
        for (VisibilityFilter filter : VisibilityFilter.values())
            choices.add(new Dropdown.Choice(null, ui.tr(filter.label), () -> visibilityFilter = filter));
        ui.dropdown.open(bounds(pointVisibility), choices, visibilityFilter.ordinal());
    }

    /** The colors that the list's scope has, and every color again. */
    private void openColors() {
        List<Dropdown.Choice> choices = new ArrayList<>();
        choices.add(new Dropdown.Choice(null, ui.tr("filter_any"), () -> colorFilter = -1));
        int current = 0;
        if (pending != null)
            for (int color : pending.points().stream()
                    .filter(WaypointAccess.Point::editable)
                    .mapToInt(WaypointAccess.Point::color)
                    .sorted()
                    .distinct()
                    .toArray()) {
                if (color == colorFilter) current = choices.size();
                choices.add(new Dropdown.Choice(
                        Item.DYE,
                        ui.waypoints.colorName(color),
                        () -> colorFilter = color,
                        ui.waypoints.colorRgb(color)));
            }
        ui.dropdown.open(bounds(pointColor), choices, current);
    }

    private static Rect bounds(SkinButton button) {
        return new Rect(button.getX(), button.getY(), button.getWidth(), button.getHeight());
    }

    void createWaypointWidgets() {
        scopeSelection = skin(Skin.Kind.NORMAL, null, "points_framed", () -> showScope(true));
        ui.tip(scopeSelection, ui.tr("point_scope_tooltip"));
        scopeAll = skin(Skin.Kind.NORMAL, null, "points_all", () -> showScope(false));
        ui.tip(scopeAll, ui.tr("point_scope_tooltip"));
        pointVisibility =
                ui.add(new SkinButton(SkinButton.Look.DROPDOWN, null, ui.tr("filter_any"), button -> openShows()));
        pointColor = ui.add(
                new SkinButton(SkinButton.Look.DROPDOWN, null, ui.tr("filter_by_color"), button -> openColors()));
        pointRename = skin(Skin.Kind.NORMAL, Item.TAG, "button_name", this::startRenaming);
        ui.tip(pointRename, ui.tr("point_rename_tooltip"));
        pointHide = skin(Skin.Kind.NORMAL, Item.EYE, "button_hide", this::toggleHidden);
        pointDelete = skin(Skin.Kind.DANGER, Item.LAVA, "button_delete", this::confirmPointDelete);
        EditBox search = ui.field(DialogField.POINT_SEARCH);
        ((SkinField) search).lead = 10;
        search.setHint(ui.tr("find_name").copy().withColor(Skin.PLACEHOLDER & 0xFFFFFF));
        search.setResponder(value -> modalScroll = 0);
    }

    private SkinButton skin(Skin.Kind kind, Item item, String key, Runnable action) {
        return ui.add(SkinButton.of(kind, item, ui.tr(key), button -> action.run()));
    }
}
