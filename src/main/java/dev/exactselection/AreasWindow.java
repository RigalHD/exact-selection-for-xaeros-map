package dev.exactselection;

import static dev.exactselection.ExactSelectionController.place;
import static dev.exactselection.SelectionTip.formatLength;
import static dev.exactselection.SelectionTip.shown;

import com.mojang.blaze3d.platform.InputConstants;
import dev.exactselection.ExactSelectionController.Dialog;
import dev.exactselection.ExactSelectionController.DialogField;
import dev.exactselection.SavedAreaStore.Area;
import dev.exactselection.SavedAreaStore.Group;
import dev.exactselection.SavedAreaStore.State;
import dev.exactselection.SelectionTip.Metric;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Util;

/**
 * The Areas window: a tab for each group, the list with each area's shape, and the card of what is chosen. On a low
 * screen the list and the card are two pages of it.
 */
final class AreasWindow extends UiPart {
    /** The tab of every area, of the areas in no group, and the tab that makes a group. */
    static final String ALL = "", UNGROUPED = "-", NEW_GROUP = "+";

    private static final int WIDTH = 234, ROW = 20, FEWEST_ROWS = 3, MOST_ROWS = 6;
    private static final int LIST_TOP = 52, CARD_HEIGHT = 171, PAGE_CARD_TOP = 30, TAB_STEP = 29, TAB_WIDTH = 30;
    /** The most tabs the window's width holds. */
    private static final int TABS = 8;
    /** A screen lower than this shows the list and the card as two pages. */
    private static final int PAGED_HEIGHT = 330;

    private SkinButton emptyOutline,
            emptyImport,
            brokenFolder,
            newGroupTab,
            editGroupButton,
            saveSelectionButton,
            editShapeButton,
            areaExportButton,
            deleteButton,
            areaSaveChanges;
    private SkinButton areaRevert, areaVisibility, areaSelectAll, areaClearSelection, openCard, cardBack;
    private SkinButton areaRestore, areaSortButton, groupAssign;
    /** A rectangle corner by compass direction; north is -Z and west is -X, as in Minecraft. */
    enum Corner {
        NORTH_WEST("corner_nw", false, false),
        NORTH_EAST("corner_ne", true, false),
        SOUTH_WEST("corner_sw", false, true),
        SOUTH_EAST("corner_se", true, true);

        /** The label of the corner in the area's details. */
        final String key;

        private final boolean east, south;

        Corner(String key, boolean east, boolean south) {
            this.key = key;
            this.east = east;
            this.south = south;
        }

        /** The corner block as "X Z". */
        String coordinates(SelectionBounds b) {
            return (east ? b.maxX() : b.minX()) + " " + (south ? b.maxZ() : b.minZ());
        }
    }

    /** What a value of the one checked area can put on the clipboard. */
    enum AreaCopy {
        NAME("copy_name_tooltip", null, null),
        /** A rectangle's north-west corner, or every vertex of a polygon or a route. */
        NORTH_WEST("copy_corner_nw_tooltip", Metric.CORNER_A, Corner.NORTH_WEST),
        NORTH_EAST("copy_corner_ne_tooltip", null, Corner.NORTH_EAST),
        SOUTH_WEST("copy_corner_sw_tooltip", null, Corner.SOUTH_WEST),
        SOUTH_EAST("copy_corner_se_tooltip", null, Corner.SOUTH_EAST),
        WIDTH("copy_width_tooltip", Metric.WIDTH, null),
        LENGTH("copy_length_tooltip", Metric.LENGTH, null),
        AREA("copy_area_tooltip", Metric.AREA, null),
        PERIMETER("copy_perimeter_tooltip", Metric.PERIMETER, null);

        final String tooltip;
        /** What is copied of a shape that is not a rectangle, or of any shape when it has no corner. */
        final Metric metric;

        final Corner corner;

        AreaCopy(String tooltip, Metric metric, Corner corner) {
            this.tooltip = tooltip;
            this.metric = metric;
            this.corner = corner;
        }
    }

    /** List order of the Areas window; LAYER is the drawing order, the bottom area first. */
    enum AreaSort {
        LAYER("order_layers"),
        NAME("order_name"),
        VISIBILITY("order_visible");

        final String key;

        AreaSort(String key) {
            this.key = key;
        }
    }

    AreaSort areaSort = AreaSort.LAYER;
    /** Filters the Areas window list by name; cleared whenever the window opens. */
    SkinField areaSearch;

    /** The tab whose areas the list shows: {@link #ALL}, {@link #UNGROUPED} or a group's id. */
    String tab = ALL;

    private int tabScroll;
    /** On a low screen: whether the card's page is open instead of the list's. */
    boolean cardPage;
    /** The last row clicked without Shift; Shift+click checks the range from it. */
    String areaAnchorId;
    /** The row last clicked plainly and when, to catch the second click of a double click. */
    private long lastTabAt;

    private String lastRowId;

    private long lastRowAt;

    /** What the left button holds since its press on the window. */
    private enum Held {
        NONE,
        ROW,
        SLIDER
    }

    private Held held = Held.NONE;
    private double pressX, pressY;
    /** The areas a held row drags, once the pointer has moved. */
    private Set<String> dragged = Set.of();

    boolean dragging;
    /** A press on one of several chosen rows chooses it alone only when the button is let go without a drag. */
    private String pendingOnly;

    final Window window = new Window() {
        @Override
        boolean closeCross() {
            return false;
        }

        @Override
        int width() {
            return WIDTH;
        }

        @Override
        int height() {
            return windowHeight();
        }

        @Override
        int grownHeight() {
            return stateShown() || paged() ? windowHeight() : LIST_TOP + 6 + rows() * ROW + CARD_HEIGHT;
        }

        @Override
        int top() {
            return onCardPage() ? minTop() : 49;
        }

        @Override
        int minTop() {
            return onCardPage() ? 4 : 35;
        }

        @Override
        String title() {
            return "areas_window";
        }

        @Override
        Component heading() {
            return headingText();
        }

        @Override
        int titleY() {
            return 12;
        }

        @Override
        boolean covers(Rect r, double x, double y) {
            if (r.contains(x, y)) return true;
            for (int i = 0; i < tabs().size(); i++) {
                Rect t = tabRect(i);
                if (t != null && t.contains(x, y)) return true;
            }
            return false;
        }

        @Override
        void show() {
            showAreaWidgets();
        }

        @Override
        void layout(Rect r, int buttonY) {
            areaScroll = Math.max(0, Math.min(areaScroll, displayedAreas().size() - rows()));
            layoutAreas(r.x(), r.y(), r.width(), r.height());
        }

        @Override
        void render(GuiGraphicsExtractor g, Rect r) {
            renderAreas(g, r);
        }

        @Override
        void renderOver(GuiGraphicsExtractor g, Rect r) {
            // The magnifying glass lies inside the search field's frame, so it is drawn after the widgets.
            if (areaSearch.visible) Item.SPY.draw(g, r.x() + 10, r.y() + 35, 8, 0, 1);
            renderHover(g, r);
        }

        @Override
        void click(MouseButtonEvent event, Rect r) {
            clickAreas(event, r);
        }

        @Override
        void rightClick(MouseButtonEvent event, Rect r) {
            if (openTabAt(event.x(), event.y())) return;
            if (!cardShown()) return;
            int dye = ColorPick.dyeAt(r.x() + 8, dyesTop(r), event.x(), event.y());
            if (dye >= 0 && !ui.loadFailed)
                ui.colorPick.open(r.x() + 2, dyesTop(r) - ColorPick.POPUP_HEIGHT - 2, dye, AreasWindow.this::color);
        }

        @Override
        void drag(double x, double y) {
            dragTo(x, y);
        }

        @Override
        void release(double x, double y) {
            releaseAt(x, y);
        }

        @Override
        boolean key(KeyEvent event) {
            return areaKey(event);
        }

        @Override
        void scroll(int step, Rect r, double x, double y) {
            wheel(step, r, x, y);
        }
    };

    String areaId;
    final Set<String> selectedAreaIds = new LinkedHashSet<>();

    private AreaGeometry overlapGeometry;
    private State overlapState;
    private Set<String> overlapIds = Set.of();

    private State sortedState;
    private AreaSort sortedBy;
    private String sortedQuery = "", sortedTab = ALL;
    private List<Area> sortedAreas = List.of();
    /** How many areas the tab has without the search. */
    private int areasInTab;

    int areaScroll;

    AreasWindow(ExactSelectionController ui) {
        super(ui);
    }

    /** Checks only this area, as a click on its row does. */
    void checkOnly(Area area) {
        selectedAreaIds.clear();
        selectedAreaIds.add(area.id());
        areaId = area.id();
        areaAnchorId = area.id();
        ui.searchWindow.opened(area.id());
    }

    /** Scrolls so the area's row is visible; a row the search hides leaves the list where it was. */
    void scrollTo(Area area) {
        if (!inTab(area)) tab = ALL;
        List<Area> shown = displayedAreas();
        int index = shown.indexOf(area);
        if (index >= 0) areaScroll = Math.max(0, Math.min(index, shown.size() - rows()));
    }

    /** The map moved to another world: nothing checked, the list at its top. */
    void forgetAreas() {
        areaId = null;
        areaScroll = 0;
        tab = ALL;
        tabScroll = 0;
        selectedAreaIds.clear();
    }

    /** The window opens with nothing checked; properties apply only to areas the user picks. */
    void resetForOpening() {
        areaSearch.setValue("");
        selectedAreaIds.clear();
        areaId = null;
        areaAnchorId = null;
        cardPage = false;
        stopDrag();
        ui.areaEdits.areaDraft.clear();
        ui.setDialogValue(DialogField.AREA_NAME, "");
        ui.message = "";
    }

    void syncAreaSelection() {
        List<Area> areas = ui.areas();
        Set<String> existing = new HashSet<>();
        for (Area area : areas) existing.add(area.id());
        selectedAreaIds.retainAll(existing);
        if (!selectedAreaIds.contains(areaId)) areaId = lastOf(selectedAreaIds);
        ui.detachMissingSource();
        // History replaced the stored areas; a draft based on the old values no longer applies.
        ui.areaEdits.areaDraft.clear();
        syncNameField();
    }

    Area area(String id) {
        return ui.areas().stream()
                .filter(a -> Objects.equals(a.id(), id))
                .findFirst()
                .orElse(null);
    }

    Area selectedArea() {
        return area(areaId);
    }

    private static String lastOf(Set<String> ids) {
        return ids.stream().reduce((first, last) -> last).orElse(null);
    }

    /** The name field holds the name of the one checked area, and nothing otherwise. */
    void syncNameField() {
        ui.setDialogValue(
                DialogField.AREA_NAME,
                selectedAreaIds.size() == 1 && selectedArea() != null
                        ? selectedArea().name()
                        : "");
    }

    /**
     * The shown area under the pointer; the smallest of overlapping ones, so a plot inside a district can be picked,
     * and the upper of equal ones.
     */
    Area areaAt(MapBridge.Frame frame, double x, double y) {
        double worldX = frame.worldX(x), worldZ = frame.worldZ(y);
        Area best = null;
        for (Area area : ui.areas()) {
            AreaGeometry geometry = area.geometry();
            boolean hit = geometry.closed()
                    ? geometry.containsPoint(worldX, worldZ)
                    : ui.polygonTool.hitVertex(frame, geometry.vertices(), x, y) >= 0
                            || ui.polygonTool.hitPolygonEdge(frame, geometry.vertices(), x, y, false) >= 0;
            if (hit
                    && shownOnMap(area)
                    && (best == null || geometry.area() <= best.geometry().area())) best = area;
        }
        return best;
    }

    List<Area> selectedAreas() {
        return ui.areas().stream().filter(a -> selectedAreaIds.contains(a.id())).toList();
    }

    /** Opens the window at the area, with its card shown; false when the window could not open. */
    private boolean openAt(Area area) {
        ui.windows.openDialog(Dialog.AREAS);
        if (ui.dialog != Dialog.AREAS) return false;
        checkOnly(area);
        scrollTo(area);
        syncNameField();
        cardPage = paged();
        ui.updateVisibility();
        return true;
    }

    /** The window at the area with its name ready to be typed. */
    void editName(Area area) {
        if (openAt(area)) ui.focus(ui.field(DialogField.AREA_NAME));
    }

    /** The window at the area with the list of groups open. */
    void editGroup(Area area) {
        if (openAt(area)) openGroups();
    }

    /** The window at the area with the popup for a color of one's own. */
    void editColor(Area area) {
        if (!openAt(area)) return;
        Rect r = ui.windows.dialogRect();
        ui.colorPick.open(r.x() + 2, dyesTop(r) - ColorPick.POPUP_HEIGHT - 2, area.color() & 0xFFFFFF, this::color);
    }

    void loadArea(Area area) {
        if (area == null) return;
        ui.areaEdits.flushDraft();
        SelectionState.Snapshot before = ui.historyBase();
        ui.state.load(area.geometry(), area.id());
        ui.gesture = null;
        ui.polygonTool.turnOff();
        ui.rulerTool.setRulerMode(false);
        ui.commitSelection(before, ui.state.snapshot(), "area_load");
        ui.dialog = Dialog.NONE;
        ui.say(ui.state.geometry() instanceof PolygonGeometry ? "polygon_loaded" : "area_loaded");
        ui.focus(null);
        // Off screen the window would seem to close without doing anything.
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame != null && !ui.mapOverlays.onScreen(frame, area.geometry().bounds())) moveMapTo(area);
    }

    /** Moves the map to an area and zooms until it fills most of the screen. */
    void moveMapTo(Area area) {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null) return;
        GeometryBounds b = area.geometry().bounds();
        ui.bridge.exactselection$moveCamera(
                b.centerX(),
                b.centerZ(),
                0.8 * Math.min(frame.pixelWidth() / (double) b.width(), frame.pixelHeight() / (double) b.length()));
    }

    /** Closes the window and shows the area on the map. */
    private void showArea(Area area) {
        if (area == null) return;
        ui.windows.cancelDialog();
        moveMapTo(area);
    }

    Area editedArea() {
        return area(ui.state.source());
    }

    void applyEditedArea() {
        Area area = editedArea();
        AreaGeometry geometry = ui.state.geometry();
        if (area == null
                || geometry == null
                || !ui.polygonTool.draft.isEmpty()
                || ui.holding()
                || ui.loadFailed
                || ui.state.phase() != SelectionState.Phase.SELECTED
                || area.geometry().equals(geometry)) return;
        if (ui.areaEdits.changeArea(area, a -> a.withGeometry(geometry))) ui.say("area_applied", area.name());
    }

    /** Ids of saved areas sharing a positive area with the finished selection; cached per selection and store state. */
    Set<String> areasInSelection() {
        AreaGeometry geometry = ui.state.phase() == SelectionState.Phase.SELECTED ? ui.state.geometry() : null;
        if (geometry != overlapGeometry || ui.areaStore.state() != overlapState) {
            overlapGeometry = geometry;
            overlapState = ui.areaStore.state();
            Set<String> ids = new LinkedHashSet<>();
            if (geometry != null)
                for (Area area : overlapState.areas()) if (area.geometry().overlaps(geometry)) ids.add(area.id());
            overlapIds = ids;
        }
        return overlapIds;
    }

    void openAreasInSelection() {
        Set<String> ids = areasInSelection();
        if (ids.isEmpty()) return;
        ui.windows.openDialog(Dialog.AREAS);
        if (ui.dialog != Dialog.AREAS) return;
        tab = ALL;
        selectedAreaIds.addAll(ids);
        areaId = lastOf(ids);
        syncNameField();
        ui.say("areas_in_selection_opened", ids.size());
    }

    private boolean paged() {
        return ui.screen.height < PAGED_HEIGHT;
    }

    /** Whether the low screen shows the card's page now. */
    private boolean onCardPage() {
        return paged() && cardPage && !selectedAreaIds.isEmpty();
    }

    private boolean cardShown() {
        return !selectedAreaIds.isEmpty() && (!paged() || cardPage);
    }

    /** How many rows the list has: as many as the tab has areas, whatever the search leaves of them, if they fit. */
    int rows() {
        int available = ui.screen.height - 4 - 35;
        int fit = paged()
                ? (available - 79) / ROW
                : Math.min(MOST_ROWS, (available - (LIST_TOP + 6 + CARD_HEIGHT)) / ROW);
        displayedAreas();
        // An empty group says why in place of the rows, which takes the room of two.
        return Math.max(areasInTab == 0 ? 2 : 1, Math.min(Math.max(FEWEST_ROWS, fit), areasInTab));
    }

    private int windowHeight() {
        // Nothing to list: the state with a margin above and below it.
        if (stateShown()) return 28 + stateHeight() + 24;
        if (onCardPage()) return PAGE_CARD_TOP + CARD_HEIGHT;
        if (paged()) return rows() * ROW + 79;
        int card = cardShown() ? CARD_HEIGHT : hintHeight() + 51;
        return LIST_TOP + 6 + rows() * ROW + card;
    }

    /** The hint that stands for the card while nothing is chosen, down to the buttons under it. */
    private int hintHeight() {
        return 10 + 10 * selectionHint().size();
    }

    /** How to choose areas: a click, and the key of this system for one more. */
    private List<Component> selectionHint() {
        return List.of(ui.tr("areas_hint_click"), ui.tr("areas_hint_add", Hotbar.command()), ui.tr("areas_hint_range"));
    }

    /** Just under the list. */
    private int listBottom(Rect r) {
        return r.y() + LIST_TOP + rows() * ROW + 1;
    }

    private int cardTop(Rect r) {
        return onCardPage() ? r.y() + PAGE_CARD_TOP : listBottom(r) + 5;
    }

    private boolean several() {
        return selectedAreaIds.size() > 1;
    }

    int dyesTop(Rect r) {
        return cardTop(r) + (several() ? 60 : 76);
    }

    Rect sliderTrack(Rect r) {
        return new Rect(r.x() + 56, cardTop(r) + (several() ? 101 : 116), 146, 14);
    }

    /** The card's picture of the one chosen area. */
    Rect shapeRect() {
        Rect r = ui.windows.dialogRect();
        return new Rect(r.x() + 10, cardTop(r) + 2, 75, 66);
    }

    /** The card's lines that a click copies: the area, the perimeter and the overlap of two. */
    Rect metricRect(int index) {
        Rect r = ui.windows.dialogRect();
        int left = r.x() + (several() ? 86 : 95);
        return new Rect(left, cardTop(r) + (several() ? 14 : 44) + 12 * index, r.x() + 226 - left, 11);
    }

    /** The tabs from the left: every area, each group, no group, and a new group. */
    List<String> tabs() {
        List<String> tabs = new ArrayList<>();
        tabs.add(ALL);
        for (Group group : ui.groups()) tabs.add(group.id());
        tabs.add(UNGROUPED);
        tabs.add(NEW_GROUP);
        return tabs;
    }

    /** Where the tab at {@code index} stands; null while it is scrolled out or the window shows no tabs. */
    Rect tabRect(int index) {
        int shown = index - tabScroll;
        if (ui.dialog != Dialog.AREAS || onCardPage() || shown < 0 || shown >= TABS) return null;
        Rect r = ui.windows.dialogRect();
        boolean current = tabs().get(index).equals(tab);
        return new Rect(r.x() + shown * TAB_STEP, r.y() - (current ? 30 : 24), TAB_WIDTH, current ? 31 : 25);
    }

    /** The row of the area at {@code index} of {@link #displayedAreas()}; null while it is scrolled out. */
    Rect rowRect(int index) {
        int shown = index - areaScroll;
        if (ui.dialog != Dialog.AREAS || onCardPage() || shown < 0 || shown >= rows()) return null;
        Rect r = ui.windows.dialogRect();
        int width = displayedAreas().size() > rows() ? 205 : 218;
        return new Rect(r.x() + 8, r.y() + LIST_TOP + shown * ROW, width, ROW - 1);
    }

    /** The eye at the right end of a row, which shows or hides its area. */
    Rect eyeRect(int index) {
        Rect row = rowRect(index);
        return row == null ? null : new Rect(row.right() - 18, row.y() + 1, 16, 16);
    }

    private Component headingText() {
        Font font = ui.mc.font;
        if (onCardPage())
            return several() || selectedArea() == null
                    ? ui.tr("chosen", selectedAreaIds.size())
                    : Component.literal(Skin.fit(font, selectedArea().name(), 190));
        if (tab.equals(ALL)) return ui.tr("tab_all");
        if (tab.equals(UNGROUPED)) return ui.tr("group_none");
        Group group = ui.groupsWindow.findGroup(tab);
        return group == null ? ui.tr("tab_all") : Component.literal(Skin.fit(font, group.name(), 118));
    }

    /** Whether the tab is a group's. */
    private boolean groupTab() {
        return ui.groupsWindow.findGroup(tab) != null;
    }

    private boolean inTab(Area area) {
        if (tab.equals(ALL)) return true;
        Group group = ui.groupsWindow.findGroup(area.groupId());
        return tab.equals(UNGROUPED)
                ? group == null
                : group != null && group.id().equals(tab);
    }

    /**
     * The areas of the current tab in the chosen order, matching the search; rows, Shift ranges, Select all and
     * scrolling all use it. Cached per store state, tab, order and search.
     */
    List<Area> displayedAreas() {
        if (!tab.equals(ALL) && !tab.equals(UNGROUPED) && ui.groupsWindow.findGroup(tab) == null) tab = ALL;
        String query = areaSearch == null ? "" : areaSearch.getValue().trim().toLowerCase(Locale.ROOT);
        if (ui.areaStore.state() != sortedState
                || areaSort != sortedBy
                || !query.equals(sortedQuery)
                || !tab.equals(sortedTab)) {
            sortedState = ui.areaStore.state();
            sortedBy = areaSort;
            sortedQuery = query;
            sortedTab = tab;
            List<Area> all =
                    sortAreas(sortedState.areas()).stream().filter(this::inTab).toList();
            areasInTab = all.size();
            sortedAreas = all.stream()
                    .filter(area -> area.name().toLowerCase(Locale.ROOT).contains(query))
                    .toList();
        }
        return sortedAreas;
    }

    private List<Area> sortAreas(List<Area> stored) {
        Collator collator = Collator.getInstance();
        collator.setStrength(Collator.SECONDARY);
        Comparator<Area> byName = (a, b) -> collator.compare(a.name(), b.name());
        return switch (areaSort) {
            case LAYER -> stored;
            case NAME -> stored.stream().sorted(byName).toList();
            // Shown first; an area hidden by itself or by its group counts as hidden.
            case VISIBILITY ->
                stored.stream()
                        .sorted(Comparator.<Area, Boolean>comparing(a -> !shownOnMap(a))
                                .thenComparing(byName))
                        .toList();
        };
    }

    boolean shownOnMap(Area area) {
        Group group = ui.groupsWindow.findGroup(area.groupId());
        return area.visible() && (group == null || group.visible());
    }

    void chooseTab(String next) {
        ui.areaEdits.flushDraft();
        tab = next;
        areaScroll = 0;
        int index = tabs().indexOf(next);
        tabScroll = Math.max(index - TABS + 1, Math.min(tabScroll, Math.max(0, index)));
    }

    /** A left press on the map beside the window: the area under it is chosen; Ctrl or Shift adds it. */
    void pickOnMap(double x, double y, int modifiers) {
        MapBridge.Frame frame = ui.checkedFrame();
        if (frame == null) return;
        ui.areaEdits.flushDraft();
        Area area = areaAt(frame, x, y);
        boolean add =
                (modifiers & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER | InputConstants.MOD_SHIFT)) != 0;
        if (!add) selectedAreaIds.clear();
        if (area == null) areaId = lastOf(selectedAreaIds);
        else if (add && selectedAreaIds.remove(area.id())) areaId = lastOf(selectedAreaIds);
        else {
            selectedAreaIds.add(area.id());
            areaId = areaAnchorId = area.id();
            scrollTo(area);
            ui.searchWindow.opened(area.id());
        }
        syncNameField();
        ui.focus(null);
    }

    private void pressRow(Area area, MouseButtonEvent event) {
        ui.areaEdits.flushDraft();
        ui.searchWindow.opened(area.id());
        boolean toggle = (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0;
        boolean range = (event.modifiers() & InputConstants.MOD_SHIFT) != 0;
        boolean plain = !toggle && !range;
        // A second plain click on a row shows the area; 500 ms as for sides and vertices on the map.
        boolean again = plain && area.id().equals(lastRowId) && Util.getMillis() - lastRowAt < 500;
        lastRowId = plain && !again ? area.id() : null;
        lastRowAt = Util.getMillis();
        if (again) {
            showArea(area);
            return;
        }
        List<Area> areas = displayedAreas();
        int index = areas.indexOf(area), anchor = -1;
        for (int i = 0; i < areas.size(); i++) if (areas.get(i).id().equals(areaAnchorId)) anchor = i;
        pendingOnly = null;
        // Like file managers: Ctrl/Cmd toggles one row, Shift checks the range from the last plainly clicked row,
        // and both together add that range. A press on one of several chosen rows may be the start of dragging them
        // all, so it chooses that row alone only when let go.
        if (range && anchor >= 0) {
            if (!toggle) selectedAreaIds.clear();
            for (int i = Math.min(anchor, index); i <= Math.max(anchor, index); i++)
                selectedAreaIds.add(areas.get(i).id());
        } else if (plain && several() && selectedAreaIds.contains(area.id())) {
            pendingOnly = area.id();
            areaAnchorId = area.id();
        } else {
            if (!toggle) selectedAreaIds.clear();
            if (!selectedAreaIds.remove(area.id()) || !toggle) selectedAreaIds.add(area.id());
            areaAnchorId = area.id();
        }
        areaId = selectedAreaIds.contains(area.id()) ? area.id() : lastOf(selectedAreaIds);
        syncNameField();
        ui.focus(null);
        if (!plain) return;
        held = Held.ROW;
        pressX = dragX = event.x();
        pressY = dragY = event.y();
        dragged = new LinkedHashSet<>(selectedAreaIds);
    }

    private double dragX, dragY;

    private void stopDrag() {
        held = Held.NONE;
        dragging = false;
        dragged = Set.of();
        pendingOnly = null;
    }

    private void dragTo(double x, double y) {
        if (held == Held.SLIDER) slide(x);
        if (held != Held.ROW) return;
        dragX = x;
        dragY = y;
        if (!dragging && Math.hypot(x - pressX, y - pressY) > 4) dragging = true;
    }

    /** The tab a held row would be dropped on, or -1. */
    private int dropTab() {
        if (!dragging) return -1;
        List<String> tabs = tabs();
        for (int i = 0; i < tabs.size(); i++) {
            Rect t = tabRect(i);
            if (!tabs.get(i).equals(ALL) && t != null && t.contains(dragX, dragY)) return i;
        }
        return -1;
    }

    private void releaseAt(double x, double y) {
        if (held == Held.SLIDER) {
            held = Held.NONE;
            ui.areaEdits.stage(ModSettings.Field.OPACITY);
            return;
        }
        if (held != Held.ROW) return;
        dragTo(x, y);
        if (dragging) {
            int target = dropTab();
            Set<String> ids = dragged;
            if (target >= 0) {
                String to = tabs().get(target);
                if (to.equals(NEW_GROUP)) ui.groupsWindow.openNew(Set.copyOf(ids));
                else moveTo(ids, to.equals(UNGROUPED) ? null : to);
            }
        } else {
            Area only = area(pendingOnly);
            if (only != null) {
                checkOnly(only);
                syncNameField();
            }
            // On the low screen a plain click opens the card's page.
            if (paged() && !selectedAreaIds.isEmpty()) cardPage = true;
        }
        stopDrag();
    }

    /** Puts the areas into a group, or with null out of their groups, as one undo step. */
    private void moveTo(Set<String> ids, String groupId) {
        if (ui.loadFailed) return;
        Group group = ui.groupsWindow.findGroup(groupId);
        List<Area> areas = ui.areas().stream()
                .map(a -> ids.contains(a.id()) ? a.withGroup(groupId) : a)
                .toList();
        if (ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, ui.groups()), "area_update"))
            ui.say(
                    "group_assigned",
                    ids.size(),
                    group == null ? ui.tr("group_none").getString() : group.name());
    }

    /** The group chosen in the card: an unsaved change until autosave or Save writes it. */
    private void setGroup(String groupId) {
        if (selectedAreaIds.isEmpty() || ui.loadFailed) return;
        Group group = ui.groupsWindow.findGroup(groupId);
        ui.areaEdits.areaDraft.groupSet = true;
        ui.areaEdits.areaDraft.groupId = groupId;
        ui.say(
                ui.autosave.covers(ModSettings.Field.GROUP) ? "group_assigned" : "group_staged",
                selectedAreaIds.size(),
                group == null ? ui.tr("group_none").getString() : group.name());
        ui.areaEdits.stage(ModSettings.Field.GROUP);
    }

    /** The group the chosen areas share or are about to get; null for none or for several. */
    private String shownGroup() {
        AreaDraft draft = ui.areaEdits.areaDraft;
        if (draft.groupSet) return draft.groupId;
        List<Area> areas = selectedAreas();
        if (areas.isEmpty()
                || areas.stream()
                        .anyMatch(a -> !Objects.equals(a.groupId(), areas.get(0).groupId()))) return null;
        return areas.get(0).groupId();
    }

    private String shownGroupName() {
        Group group = ui.groupsWindow.findGroup(shownGroup());
        if (group != null) return group.name();
        List<Area> areas = selectedAreas();
        boolean mixed = !ui.areaEdits.areaDraft.groupSet
                && areas.stream().map(Area::groupId).distinct().count() > 1;
        return ui.tr(mixed ? "group_mixed" : "group_none").getString();
    }

    private void openGroups() {
        List<Dropdown.Choice> choices = new ArrayList<>();
        int current = -1;
        for (Group group : ui.groups()) {
            if (group.id().equals(shownGroup())) current = choices.size();
            choices.add(new Dropdown.Choice(
                    GroupsWindow.icon(group),
                    Component.literal(group.name()),
                    () -> setGroup(group.id()),
                    Item.BANNER_COLOR,
                    () -> ui.groupsWindow.openGroup(group.id())));
        }
        // With mixed groups nothing is chosen; otherwise "no group" is what an area in none shows.
        if (current < 0 && shownGroupName().equals(ui.tr("group_none").getString())) current = choices.size();
        choices.add(new Dropdown.Choice(Item.PAPER, ui.tr("group_none"), () -> setGroup(null)));
        choices.add(new Dropdown.Choice(
                Item.EMERALD, ui.tr("tab_new_group"), () -> ui.groupsWindow.openNew(Set.copyOf(selectedAreaIds))));
        ui.dropdown.open(bounds(groupAssign), choices, current);
    }

    private void openOrder() {
        List<Dropdown.Choice> choices = new ArrayList<>();
        for (AreaSort sort : AreaSort.values())
            choices.add(new Dropdown.Choice(null, ui.tr(sort.key), () -> {
                areaSort = sort;
                areaScroll = 0;
            }));
        ui.dropdown.open(bounds(areaSortButton), choices, areaSort.ordinal());
    }

    /** What the card's picture can put on the clipboard. */
    private void openCopies() {
        Area area = selectedArea();
        if (area == null) return;
        boolean rectangle = area.geometry() instanceof RectangleGeometry,
                closed = area.geometry().closed();
        List<Dropdown.Choice> choices = new ArrayList<>();
        for (AreaCopy copy : AreaCopy.values()) {
            boolean offered = switch (copy) {
                case NAME, NORTH_WEST, PERIMETER -> true;
                case NORTH_EAST, SOUTH_WEST, SOUTH_EAST, WIDTH, LENGTH -> rectangle;
                case AREA -> closed;
            };
            if (!offered) continue;
            String key = copy == AreaCopy.NORTH_WEST && !rectangle ? "copy_coordinates_tooltip" : copy.tooltip;
            choices.add(new Dropdown.Choice(null, ui.tr(key), () -> copy(copy)));
        }
        ui.dropdown.open(shapeRect(), choices, -1);
    }

    private static Rect bounds(AbstractWidget widget) {
        return new Rect(widget.getX(), widget.getY(), widget.getWidth(), widget.getHeight());
    }

    void copy(AreaCopy copy) {
        Area area = selectedAreas().size() == 1 ? selectedArea() : null;
        if (area == null) return;
        if (copy == AreaCopy.NAME) ui.selectionTip.copyToClipboard(area.name());
        else if (copy.corner != null && area.geometry() instanceof RectangleGeometry)
            ui.selectionTip.copyToClipboard(copy.corner.coordinates(area.bounds()));
        else if (copy.metric != null) ui.selectionTip.copyMetric(copy.metric, area.geometry(), area.bounds());
    }

    private void copyValue(double value) {
        ui.selectionTip.copyToClipboard(
                ui.autosave.rounding() == ModSettings.Rounding.EXACT
                        ? formatLength(value)
                        : ui.selectionTip.rounded(value));
    }

    private double totalArea() {
        return GroupsWindow.totalArea(selectedAreas());
    }

    private double totalPerimeter() {
        return selectedAreas().stream()
                .mapToDouble(a -> a.geometry().perimeter())
                .sum();
    }

    /** The area two chosen shapes share; -1 unless exactly two closed ones are chosen. */
    double overlap() {
        List<Area> two = selectedAreas();
        if (two.size() != 2
                || !two.get(0).geometry().closed()
                || !two.get(1).geometry().closed()) return -1;
        AreaGeometry first = two.get(0).geometry(), second = two.get(1).geometry();
        // Asked for every frame the card is shown, and takes milliseconds for large shapes.
        if (first != sharedFirst || second != sharedSecond) {
            sharedFirst = first;
            sharedSecond = second;
            shared = first.sharedArea(second);
        }
        return shared;
    }

    private AreaGeometry sharedFirst, sharedSecond;
    private double shared;

    /** The color the card shows: the one not yet saved, or else the first chosen area's. */
    private Area primary() {
        List<Area> checked = selectedAreas();
        return checked.size() == 1 ? selectedArea() : checked.isEmpty() ? null : checked.get(0);
    }

    private void color(int color) {
        Area area = primary();
        if (area == null || ui.loadFailed) return;
        // Choosing the color one area already has is no change to save.
        ui.areaEdits.areaDraft.color = !several() && area.color() == color ? null : color;
        ui.areaEdits.stage(ModSettings.Field.COLOR);
    }

    private int opacity() {
        Area area = primary();
        Integer draft = ui.areaEdits.areaDraft.opacity;
        return draft != null ? draft : area == null ? 0 : area.opacity();
    }

    private void setOpacity(int value) {
        Area area = primary();
        if (area == null || ui.loadFailed) return;
        ui.areaEdits.areaDraft.opacity =
                !several() && area.opacity() == value ? null : Math.max(0, Math.min(100, value));
    }

    private void slide(double x) {
        Rect track = sliderTrack(ui.windows.dialogRect());
        setOpacity((int) Math.round((x - track.x() - 4) / (track.width() - 8) * 100));
    }

    /** Whether any chosen area has an inside to fill; routes have none. */
    private boolean fills() {
        return selectedAreas().stream().anyMatch(a -> a.geometry().closed());
    }

    private void toggleShown(Area area) {
        if (ui.loadFailed) return;
        ui.areaEdits.flushDraft();
        if (ui.areaEdits.changeArea(area, a -> a.withVisible(!area.visible())))
            ui.say(area.visible() ? "areas_hidden" : "areas_shown", 1);
    }

    private void wheel(int step, Rect r, double x, double y) {
        for (int i = 0; i < tabs().size(); i++) {
            Rect t = tabRect(i);
            if (t != null && t.contains(x, y)) {
                tabScroll = Math.max(0, Math.min(tabScroll - step, tabs().size() - TABS));
                return;
            }
        }
        Rect track = sliderTrack(r);
        if (cardShown()
                && fills()
                && x >= track.x() - 4
                && x < track.right() + 26
                && y >= track.y() - 2
                && y < track.bottom() + 2) {
            setOpacity(opacity() + step * 5);
            ui.areaEdits.stage(ModSettings.Field.OPACITY);
            return;
        }
        if (!onCardPage())
            areaScroll = InputRouter.scrolled(areaScroll, step, displayedAreas().size(), rows());
    }

    /** Opens the window of the group whose tab is there; false with none there. */
    private boolean openTabAt(double x, double y) {
        if (onCardPage()) return false;
        List<String> tabs = tabs();
        for (int i = 0; i < tabs.size(); i++) {
            Rect t = tabRect(i);
            if (t != null && t.contains(x, y) && ui.groupsWindow.findGroup(tabs.get(i)) != null) {
                ui.groupsWindow.openGroup(tabs.get(i));
                return true;
            }
        }
        return false;
    }

    void createTabWidgets() {
        // The "+" tab makes a group.
        newGroupTab = ui.add(new SkinButton(
                SkinButton.Look.TAB, null, Component.empty(), button -> ui.groupsWindow.openNew(Set.of())));
        newGroupTab.glyph = PixelIcons.PLUS;
        editGroupButton = ui.add(SkinButton.of(
                Skin.Kind.NORMAL, Item.FEATHER, ui.tr("group_edit"), button -> ui.groupsWindow.openGroup(tab)));
    }

    private void clickAreas(MouseButtonEvent event, Rect r) {
        double x = event.x(), y = event.y();
        if (!onCardPage()) {
            List<String> tabs = tabs();
            for (int i = 0; i < tabs.size(); i++) {
                Rect t = tabRect(i);
                if (t == null || !t.contains(x, y) || tabs.get(i).equals(NEW_GROUP)) continue;
                boolean again = tabs.get(i).equals(tab);
                chooseTab(tabs.get(i));
                // A double click on a group's tab opens its window.
                boolean twice = again && Util.getMillis() - lastTabAt < 500;
                lastTabAt = Util.getMillis();
                if (twice && !tab.equals(ALL) && !tab.equals(UNGROUPED)) ui.groupsWindow.openGroup(tab);
                return;
            }
            List<Area> areas = displayedAreas();
            for (int i = 0; i < areas.size(); i++) {
                Rect row = rowRect(i);
                if (row == null || !row.contains(x, y)) continue;
                if (eyeRect(i).contains(x, y)) toggleShown(areas.get(i));
                else pressRow(areas.get(i), event);
                return;
            }
        }
        if (cardShown()) clickCard(x, y, r);
    }

    private void clickCard(double x, double y, Rect r) {
        if (!several() && shapeRect().contains(x, y)) {
            openCopies();
            return;
        }
        if (several()) {
            if (metricRect(0).contains(x, y)) copyValue(totalArea());
            else if (metricRect(1).contains(x, y)) copyValue(totalPerimeter());
            else if (metricRect(2).contains(x, y) && overlap() > 0) copyValue(overlap());
        } else if (metricRect(0).contains(x, y))
            copy(selectedArea() != null && !selectedArea().geometry().closed() ? AreaCopy.PERIMETER : AreaCopy.AREA);
        else if (metricRect(1).contains(x, y)) copy(AreaCopy.PERIMETER);
        if (ui.loadFailed) return;
        int dye = ColorPick.dyeAt(r.x() + 8, dyesTop(r), x, y);
        if (dye >= 0) color(dye);
        Rect track = sliderTrack(r);
        if (fills() && new Rect(track.x() - 4, track.y() - 2, track.width() + 8, track.height() + 4).contains(x, y)) {
            held = Held.SLIDER;
            slide(x);
        }
    }

    private boolean areaKey(KeyEvent event) {
        if (dragging && event.key() == InputConstants.KEY_ESCAPE) {
            stopDrag();
            return true;
        }
        boolean editing = ui.screen.getFocused() instanceof EditBox field && ui.widgets.contains(field);
        if (editing) return false;
        if (event.key() == InputConstants.KEY_DELETE) {
            confirmAreaDelete();
            return true;
        }
        if (event.key() == InputConstants.KEY_A
                && (event.modifiers() & (InputConstants.MOD_CONTROL | InputConstants.MOD_SUPER)) != 0) {
            selectAllAreas();
            return true;
        }
        return false;
    }

    /** Deletes the chosen areas at once; the message that follows can undo it. */
    void confirmAreaDelete() {
        if (ui.checkedFrame() == null || !ui.enabled() || ui.dialog != Dialog.AREAS || ui.loadFailed) return;
        if (delete(Set.copyOf(selectedAreaIds))) ui.focus(null);
    }

    /** Delete from over the map; the selection goes only when it was one of these areas opened for editing. */
    void deleteFromMap(Set<String> ids) {
        if (ui.checkedFrame() == null || ui.loadFailed) return;
        // Before the deletion, so the message's Undo undoes the deletion and not the clearing.
        if (ui.state.source() != null && ids.contains(ui.state.source())) ui.reset();
        delete(ids);
    }

    private boolean delete(Set<String> ids) {
        List<Area> areas = new ArrayList<>(ui.areas());
        if (!areas.removeIf(area -> ids.contains(area.id()))) return false;
        int count = ui.areas().size() - areas.size();
        if (!ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, ui.groups()), "area_delete")) return false;
        areaId = null;
        selectedAreaIds.clear();
        cardPage = false;
        ui.areaEdits.areaDraft.clear();
        ui.setDialogValue(DialogField.AREA_NAME, "");
        ui.message = "";
        ui.toasts.deleted(count);
        // Deleted from the window, the area's shape stays on the map as a new selection.
        ui.detachMissingSource();
        return true;
    }

    private void selectAllAreas() {
        ui.areaEdits.flushDraft();
        selectedAreaIds.clear();
        // With a search or in a group's tab, All checks the areas it shows.
        List<Area> areas = displayedAreas();
        for (Area area : areas) selectedAreaIds.add(area.id());
        areaId = areas.isEmpty() ? null : areas.get(areas.size() - 1).id();
        syncNameField();
    }

    private void clearAreaSelection() {
        ui.areaEdits.flushDraft();
        selectedAreaIds.clear();
        areaId = null;
        cardPage = false;
        ui.setDialogValue(DialogField.AREA_NAME, "");
    }

    private void toggleArea() {
        List<Area> targets = selectedAreas();
        if (targets.isEmpty()) return;
        boolean visible = targets.stream().noneMatch(Area::visible);
        List<Area> areas = ui.areas().stream()
                .map(a -> selectedAreaIds.contains(a.id()) ? a.withVisible(visible) : a)
                .toList();
        if (ui.areaEdits.changeAreas(ui.areaEdits.areaState(areas, ui.groups()), "area_update"))
            ui.say(visible ? "areas_shown" : "areas_hidden", targets.size());
    }

    private void revert() {
        ui.areaEdits.areaDraft.clear();
        syncNameField();
    }

    /** Whether unsaved values wait for Save, which takes the place of the card's lower buttons. */
    private boolean savePending() {
        AreaDraft draft = ui.areaEdits.areaDraft;
        return !draft.isEmpty() && (!ui.autosave.enabled() || draft.needsSave(ui.autosave));
    }

    void layoutAreas(int x, int y, int w, int h) {
        Rect r = new Rect(x, y, w, h);
        if (stateShown()) {
            Rect plus = tabRect(tabs().size() - 1);
            if (plus != null) place(newGroupTab, plus.x(), plus.y(), plus.width(), plus.height());
            // With no list to stand above, a group's button stands beside the title.
            int edit = Math.min(130, editGroupButton.fittingWidth(ui.mc.font));
            place(editGroupButton, x + w - 8 - edit, y + 7, edit, 18);
            int buttons = Skin.stateButtonY(stateTop(r), stateLines().size());
            Skin.stateButtons(
                    ui.mc.font, r, buttons, areaRestore, brokenFolder, saveSelectionButton, emptyOutline, emptyImport);
            return;
        }
        if (onCardPage()) place(cardBack, x + w - 28, y + 7, 20, 18);
        else {
            int sort = Math.max(46, Math.min(90, areaSortButton.fittingWidth(ui.mc.font)));
            place(areaSortButton, x + w - 8 - sort, y + 7, sort, 18);
            place(ui.transferWindow.areaImport, x + w - 8 - sort - 23, y + 7, 20, 18);
            // In a group's tab its button stands beside the search.
            int edit = groupTab() ? Math.min(130, editGroupButton.fittingWidth(ui.mc.font)) : -4;
            place(editGroupButton, x + w - 8 - edit, y + 30, Math.max(0, edit), 18);
            // The search field's frame reaches left of the field, around the magnifying glass.
            place(areaSearch, x + 18, y + 30, w - 30 - edit, 18);
            place(openCard, x + 8, listBottom(r) + 2, w - 16, 18);
            Rect plus = tabRect(tabs().size() - 1);
            if (plus != null) place(newGroupTab, plus.x(), plus.y(), plus.width(), plus.height());
        }
        int c = cardTop(r), half = 107;
        if (selectedAreaIds.isEmpty()) {
            int hint = hintHeight();
            place(saveSelectionButton, x + 8, paged() ? listBottom(r) + 2 : c + hint, w - 16, paged() ? 18 : 20);
            place(areaSelectAll, x + 8, c + hint + 23, half, 20);
            place(ui.transferWindow.areaExportFile, x + 119, c + hint + 23, half, 20);
        } else if (!several()) {
            place(ui.field(DialogField.AREA_NAME), x + 95, c, 131, 18);
            place(groupAssign, x + 95, c + 22, 131, 18);
            place(editShapeButton, x + 8, c + 142, 70, 20);
            place(areaExportButton, x + 81, c + 142, 70, 20);
            place(deleteButton, x + 154, c + 142, 72, 20);
            place(areaSaveChanges, x + 8, c + 142, half, 20);
            place(areaRevert, x + 119, c + 142, half, 20);
        } else {
            place(areaVisibility, x + 8, c + 124, half, 20);
            place(ui.transferWindow.areaExportFile, x + 119, c + 124, half, 20);
            place(areaClearSelection, x + 8, c + 148, half, 20);
            place(deleteButton, x + 119, c + 148, half, 20);
            place(areaSaveChanges, x + 8, c + 148, half, 20);
            place(areaRevert, x + 119, c + 148, half, 20);
        }
    }

    /** Whether the window says there is nothing to list, or that the file cannot be read, instead of the list. */
    private boolean stateShown() {
        return ui.loadFailed || ui.areas().isEmpty();
    }

    void showAreaWidgets() {
        if (stateShown()) {
            ui.show(tabRect(tabs().size() - 1) != null, newGroupTab);
            ui.show(groupTab() && !ui.loadFailed, editGroupButton);
            if (ui.loadFailed) {
                ui.show(ui.areaStore.canRestore(), areaRestore);
                ui.show(true, brokenFolder);
            } else {
                // With a selection waiting, the first button saves it: outlining again would be a step back.
                boolean waiting = ui.state.phase() == SelectionState.Phase.SELECTED;
                ui.show(true, waiting ? saveSelectionButton : emptyOutline, emptyImport);
            }
            return;
        }
        if (onCardPage()) ui.show(true, cardBack);
        else {
            ui.show(true, areaSortButton, areaSearch, ui.transferWindow.areaImport);
            ui.show(groupTab(), editGroupButton);
            ui.show(tabRect(tabs().size() - 1) != null, newGroupTab);
            ui.show(paged() && !selectedAreaIds.isEmpty(), openCard);
        }
        if (!cardShown()) {
            // The low screen's list page has room for one button under the list only.
            if (selectedAreaIds.isEmpty()) {
                ui.show(true, saveSelectionButton);
                ui.show(!paged(), areaSelectAll, ui.transferWindow.areaExportFile);
            }
            return;
        }
        boolean pending = savePending();
        if (!several()) {
            ui.show(true, ui.field(DialogField.AREA_NAME), groupAssign);
            ui.show(!pending, editShapeButton, areaExportButton, deleteButton);
        } else {
            ui.show(true, areaVisibility, ui.transferWindow.areaExportFile);
            ui.show(!pending, areaClearSelection, deleteButton);
        }
        ui.show(pending, areaSaveChanges, areaRevert);
        ui.colorPick.layout();
    }

    void updateAreaWidgets() {
        List<Area> checked = selectedAreas();
        int count = checked.size();
        Area area = count == 1 ? selectedArea() : null;
        boolean editingThis = area != null && Objects.equals(area.id(), ui.state.source());
        boolean route = area != null && !area.geometry().closed();
        editShapeButton.active = area != null && !editingThis && !route;
        editShapeButton.setMessage(ui.tr(editingThis ? "area_editing_now" : "button_borders"));
        areaExportButton.active = area != null && !route && !ui.loadFailed && !ui.mapExport.exportRunning;
        deleteButton.active = count > 0 && !ui.loadFailed;
        deleteButton.setMessage(count > 1 ? ui.tr("button_delete_count", count) : ui.tr("button_delete"));
        areaSaveChanges.active = !ui.areaEdits.areaDraft.isEmpty() && count > 0 && !ui.loadFailed;
        areaRevert.active = areaSaveChanges.active;
        boolean hide = checked.stream().anyMatch(Area::visible);
        areaVisibility.active = count > 0 && !ui.loadFailed;
        areaVisibility.setMessage(ui.tr(hide ? "button_hide" : "button_show"));
        areaVisibility.item = hide ? Item.EYE : Item.EYEOFF;
        groupAssign.active = count > 0 && !ui.loadFailed;
        Group shown = ui.groupsWindow.findGroup(shownGroup());
        groupAssign.item = shown == null ? Item.PAPER : GroupsWindow.icon(shown);
        groupAssign.setMessage(Component.literal(shownGroupName() + (ui.areaEdits.areaDraft.groupSet ? " *" : "")));
        areaClearSelection.active = count > 0;
        areaSelectAll.active =
                !ui.loadFailed && displayedAreas().stream().anyMatch(a -> !selectedAreaIds.contains(a.id()));
        saveSelectionButton.active = ui.state.phase() == SelectionState.Phase.SELECTED && !ui.loadFailed;
        ui.field(DialogField.AREA_NAME).active = count == 1 && !ui.loadFailed;
        ui.transferWindow.areaExportFile.active = !ui.loadFailed && !ui.areas().isEmpty();
        ui.transferWindow.areaExportFile.setMessage(ui.tr(count > 0 ? "button_to_file" : "areas_export"));
        ui.transferWindow.areaImport.active = !ui.loadFailed;
        areaSortButton.setMessage(ui.tr(areaSort.key));
        openCard.setMessage(Component.literal(ui.tr("chosen", count).getString() + " ›"));
        ui.tip(saveSelectionButton, ui.tr(ui.loadFailed ? ui.loadFailedKey() : "area_save_tooltip"));
        boolean state = stateShown();
        saveSelectionButton.kind = state ? Skin.Kind.PRIMARY : Skin.Kind.NORMAL;
        saveSelectionButton.item = state ? Item.EMERALD : null;
        // Two buttons share the empty window's row: the full words do not fit there in every language.
        saveSelectionButton.setMessage(ui.tr(state ? "button_save" : "area_save_selection"));
    }

    void createAreaWidgets() {
        ui.field(DialogField.AREA_NAME).setResponder(value -> {
            if (ui.syncing) return;
            Area area = selectedAreas().size() == 1 ? selectedArea() : null;
            String name = value.trim();
            ui.areaEdits.areaDraft.name = area == null || name.isEmpty() || name.equals(area.name()) ? null : name;
        });
        saveSelectionButton = ui.button("area_save_selection", () -> {
            ui.newAreaWindow.openAreaNameDialog(Dialog.AREAS);
        });
        editShapeButton = skin(Skin.Kind.NORMAL, Item.FEATHER, "button_borders", () -> loadArea(selectedArea()));
        ui.tip(editShapeButton, ui.tr("area_edit_tooltip"));
        areaExportButton = skin(Skin.Kind.NORMAL, Item.PAINT, "button_png", () -> ui.mapExport.exportSelectedArea());
        ui.tip(areaExportButton, ui.tr("area_export_tooltip"));
        deleteButton = skin(Skin.Kind.DANGER, Item.LAVA, "button_delete", this::confirmAreaDelete);
        areaSaveChanges =
                skin(Skin.Kind.PRIMARY, Item.EMERALD, "button_save", () -> ui.areaEdits.commitDraft(field -> true));
        areaRevert = skin(Skin.Kind.NORMAL, null, "button_revert", this::revert);
        areaVisibility = skin(Skin.Kind.NORMAL, Item.EYE, "button_hide", this::toggleArea);
        ui.tip(areaVisibility, ui.tr("area_visibility_rules"));
        areaSelectAll = ui.button("area_select_all", "area_select_all_tooltip", this::selectAllAreas);
        areaClearSelection = skin(Skin.Kind.NORMAL, null, "button_unselect", this::clearAreaSelection);
        areaRestore = skin(Skin.Kind.PRIMARY, Item.CLOCK, "button_revert", ui.areaEdits::restoreAreas);
        ui.tip(areaRestore, ui.tr("area_restore_tooltip"));
        emptyOutline = skin(Skin.Kind.PRIMARY, Item.FRAME, "empty_outline", ui.windows::cancelDialog);
        emptyImport =
                skin(Skin.Kind.NORMAL, Item.BOOK, "empty_import", () -> ui.transferWindow.openImport(Dialog.AREAS));
        brokenFolder =
                skin(Skin.Kind.NORMAL, Item.CHEST, "button_folder", () -> Platform.openPath(ui.areaStore.folder()));
        openCard = ui.add(new SkinButton(SkinButton.Look.BUTTON, null, Component.empty(), button -> cardPage = true));
        cardBack = ui.add(new SkinButton(SkinButton.Look.BUTTON, null, Component.empty(), button -> cardPage = false));
        cardBack.glyph = PixelIcons.LEFT;
        areaSortButton =
                ui.add(new SkinButton(SkinButton.Look.DROPDOWN, null, ui.tr(areaSort.key), button -> openOrder()));
        groupAssign = ui.add(
                new SkinButton(SkinButton.Look.DROPDOWN, Item.PAPER, ui.tr("group_none"), button -> openGroups()));
        String typedSearch = areaSearch == null ? "" : areaSearch.getValue();
        areaSearch = new SkinField(ui.mc.font, ui.tr("find_area"));
        areaSearch.lead = 10;
        areaSearch.setMaxLength(64);
        areaSearch.setValue(typedSearch);
        areaSearch.setHint(ui.tr("find_area").copy().withColor(Skin.PLACEHOLDER & 0xFFFFFF));
        areaSearch.setResponder(value -> areaScroll = 0);
        ui.add(areaSearch);
    }

    private SkinButton skin(Skin.Kind kind, Item item, String key, Runnable action) {
        return ui.add(SkinButton.of(kind, item, ui.tr(key), button -> action.run()));
    }

    private void renderAreas(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        if (stateShown()) {
            renderTabs(g);
            Skin.state(
                    g,
                    font,
                    r,
                    stateTop(r),
                    ui.loadFailed ? Item.LAVA : Item.MAP,
                    ui.tr(ui.loadFailed ? "broken_title" : "empty_title"),
                    stateLines());
            return;
        }
        if (!onCardPage()) {
            renderTabs(g);
            renderList(g, r);
        }
        if (cardShown()) renderCard(g, r);
        else if (!paged()) {
            int y = cardTop(r) + 3;
            for (Component line : selectionHint()) {
                centered(g, line, r, y, Skin.MUTED);
                y += 10;
            }
        }
    }

    /** What the state says under its title: why, and what to do. */
    private List<String> stateLines() {
        if (!ui.loadFailed)
            return List.of(
                    ui.tr("empty_text_1").getString(), ui.tr("empty_text_2").getString());
        if (ui.areaStore.canRestore())
            return List.of(
                    ui.tr("broken_text_1").getString(), ui.tr("broken_text_2").getString());
        // With nothing to bring back, the reason: a newer version's file, or one without a backup.
        return ui
                .mc
                .font
                .getSplitter()
                .splitLines(ui.tr(ui.loadFailedKey()), Windows.DOCKED_WIDTH - 20, Style.EMPTY)
                .stream()
                .map(FormattedText::getString)
                .toList();
    }

    /** Where the state starts, so that it stands in the middle under the heading. */
    private int stateTop(Rect r) {
        return r.y() + 28 + Math.max(0, (r.height() - 28 - stateHeight()) / 2);
    }

    private int stateHeight() {
        return Skin.stateButtonY(0, stateLines().size()) + 20;
    }

    private List<FormattedText> hintLines(Component text) {
        List<FormattedText> lines = ui.mc.font.getSplitter().splitLines(text, WIDTH - 16, Style.EMPTY);
        return lines.subList(0, Math.min(3, lines.size()));
    }

    private void centered(GuiGraphicsExtractor g, Component text, Rect r, int y, int color) {
        Font font = ui.mc.font;
        List<FormattedText> lines = hintLines(text);
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).getString();
            g.text(font, line, r.x() + (r.width() - font.width(line)) / 2, y + 10 * i, color, true);
        }
    }

    private void renderTabs(GuiGraphicsExtractor g) {
        List<String> tabs = tabs();
        int drop = dropTab();
        newGroupTab.on = drop == tabs.size() - 1;
        // The last one makes a group: it is a button, which draws itself.
        for (int i = 0; i < tabs.size() - 1; i++) {
            Rect t = tabRect(i);
            if (t == null) continue;
            boolean current = tabs.get(i).equals(tab);
            Skin.Tab kind = i == drop ? Skin.Tab.DROP : current ? Skin.Tab.CURRENT : Skin.Tab.OTHER;
            Skin.tab(g, kind, t.x(), t.y(), t.width(), t.height());
            Item icon = tabs.get(i).equals(ALL)
                    ? Item.COMPASS
                    : tabs.get(i).equals(UNGROUPED)
                            ? Item.PAPER
                            : GroupsWindow.icon(ui.groupsWindow.findGroup(tabs.get(i)));
            icon.draw(g, t.x() + 7, t.y() + (current ? 4 : 5));
        }
    }

    private void renderList(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        List<Area> areas = displayedAreas();
        // An empty group is not a search that found nothing.
        if (areas.isEmpty() && groupTab() && areaSearch.getValue().isBlank()) {
            centered(g, ui.tr("group_empty"), r, r.y() + LIST_TOP + 5, Skin.MUTED);
            centered(g, ui.tr("group_empty_how"), r, r.y() + LIST_TOP + 19, Skin.PLACEHOLDER);
        } else if (areas.isEmpty()) centered(g, ui.tr("area_search_empty"), r, r.y() + LIST_TOP + 5, Skin.MUTED);
        for (int i = areaScroll; i < areas.size() && i < areaScroll + rows(); i++) {
            Area area = areas.get(i);
            Rect row = rowRect(i);
            boolean chosen = selectedAreaIds.contains(area.id()), shown = shownOnMap(area);
            Skin.row(
                    g, row.x(), row.y(), row.width(), row.height(), chosen, row.contains(ui.lastMouseX, ui.lastMouseY));
            Rect slot = new Rect(row.x() + 1, row.y(), 18, 18);
            Skin.slot(g, slot.x(), slot.y(), slot.width(), slot.height(), false);
            shape(g, area, slot, 3);
            Rect eye = eyeRect(i);
            (shown ? Item.EYE : Item.EYEOFF).draw(g, eye.x(), eye.y());
            String size = sizeOf(area);
            int sizeX = eye.x() - 4 - font.width(size);
            g.text(font, size, sizeX, row.y() + 6, chosen ? Skin.CHOSEN_MUTED : Skin.MUTED, true);
            int nameColor = chosen ? Skin.CHOSEN_TEXT : shown ? Skin.TEXT : Skin.MUTED;
            g.text(
                    font,
                    Skin.fit(font, area.name(), sizeX - 4 - (row.x() + 24)),
                    row.x() + 24,
                    row.y() + 6,
                    nameColor,
                    true);
        }
        if (areas.size() > rows())
            Skin.scrollbar(
                    g,
                    r.x() + r.width() - 18,
                    r.y() + LIST_TOP,
                    rows() * ROW - 1,
                    rows() / (double) areas.size(),
                    areaScroll / (double) (areas.size() - rows()));
    }

    /** A route's length, or the width and length of a shape's bounds. */
    private static String sizeOf(Area area) {
        if (!area.geometry().closed()) return shown(formatLength(area.geometry().perimeter()));
        SelectionBounds b = area.bounds();
        return shown(Long.toString(b.width())) + " × " + shown(Long.toString(b.length()));
    }

    /** The area's shape in its color, fitted into {@code r}. */
    void shape(GuiGraphicsExtractor g, Area area, Rect r, int margin) {
        GeometryBounds b = area.geometry().bounds();
        double scale = Math.min(
                (r.width() - 2.0 * margin) / Math.max(1, b.width()),
                (r.height() - 2.0 * margin) / Math.max(1, b.length()));
        // A frame of a map that has this box in its middle.
        MapBridge.Frame frame = new MapBridge.Frame(
                null, b.centerX(), b.centerZ(), scale, 1, 2 * r.x() + r.width(), 2 * r.y() + r.height());
        int rgb = area.color() & 0xFFFFFF;
        GeometryScreenRenderer.draw(
                g,
                frame,
                area.geometry(),
                ui.screen.width,
                ui.screen.height,
                area.geometry().closed() ? 0x66000000 | rgb : 0,
                0xFF000000 | rgb,
                1);
    }

    private void line(GuiGraphicsExtractor g, String label, String value, Rect line) {
        Font font = ui.mc.font;
        g.text(font, ui.tr(label), line.x(), line.y() + 1, Skin.MUTED, true);
        g.text(font, value, line.right() - font.width(value), line.y() + 1, Skin.TITLE, true);
    }

    private void renderCard(GuiGraphicsExtractor g, Rect r) {
        Font font = ui.mc.font;
        int c = cardTop(r);
        List<Area> checked = selectedAreas();
        Area primary = primary();
        if (primary == null) return;
        if (!several()) {
            Rect shape = shapeRect();
            Skin.slot(g, shape.x(), shape.y(), shape.width(), shape.height(), false);
            shape(g, primary, shape, 6);
            if (primary.geometry().closed()) {
                line(
                        g,
                        "tip_area",
                        shown(SelectionTip.formatNumber(primary.geometry().area())),
                        metricRect(0));
                line(g, "tip_perimeter", shown(formatLength(primary.geometry().perimeter())), metricRect(1));
            } else
                line(g, "tip_line_length", shown(formatLength(primary.geometry().perimeter())), metricRect(0));
        } else {
            for (int i = 0; i < Math.min(3, checked.size()); i++) {
                Rect slot = new Rect(r.x() + 8 + 17 * i, c + 2 + 7 * i, 36, 36);
                Skin.slot(g, slot.x(), slot.y(), slot.width(), slot.height(), false);
                shape(g, checked.get(i), slot, 5);
            }
            g.text(font, ui.tr("chosen", checked.size()), r.x() + 86, c + 3, Skin.TITLE, true);
            line(g, "tip_area", shown(SelectionTip.formatNumber(totalArea())), metricRect(0));
            line(g, "tip_perimeter", shown(formatLength(totalPerimeter())), metricRect(1));
            double shared = overlap();
            if (shared >= 0) line(g, "overlap", shown(formatLength(shared)), metricRect(2));
        }
        Integer draft = ui.areaEdits.areaDraft.color;
        ui.colorPick.renderDyes(g, r.x() + 8, dyesTop(r), draft != null ? draft : primary.color());
        if (!fills()) return;
        Rect track = sliderTrack(r);
        g.text(font, Skin.fit(font, ui.tr("fill").getString(), 46), r.x() + 8, track.y() + 3, Skin.TEXT, true);
        Skin.slider(
                g,
                track.x(),
                track.y(),
                track.width(),
                track.height(),
                opacity() / 100.0,
                draft != null ? draft : primary.color(),
                held == Held.SLIDER);
        String value = opacity() + "%";
        g.text(font, value, r.x() + 226 - font.width(value), track.y() + 3, Skin.TITLE, true);
    }

    /** What follows the pointer: the dragged area and where it would go, a tab's name, or the card's details. */
    private void renderHover(GuiGraphicsExtractor g, Rect r) {
        // An open list or color popup covers what a tooltip would explain.
        if (ui.dropdown.isOpen() || ui.colorPick.isOpen()) return;
        double x = ui.lastMouseX, y = ui.lastMouseY;
        List<String> tabs = tabs();
        if (dragging) {
            Area first = dragged.isEmpty() ? null : area(dragged.iterator().next());
            if (first == null) return;
            Rect slot = new Rect((int) dragX + 8, (int) dragY + 16, 18, 18);
            g.fill(slot.x() - 1, slot.y() - 1, slot.right() + 1, slot.bottom() + 1, 0xFF0B0B0D);
            Skin.slot(g, slot.x(), slot.y(), slot.width(), slot.height(), false);
            shape(g, first, slot, 3);
            int target = dropTab();
            if (target < 0) return;
            String to = tabs.get(target);
            Component title = to.equals(NEW_GROUP)
                    ? ui.tr("drop_new")
                    : to.equals(UNGROUPED)
                            ? ui.tr("drop_out")
                            : ui.tr("drop_into", ui.groupsWindow.findGroup(to).name());
            tooltip(
                    g,
                    new Skin.Tip(
                            title,
                            Skin.GREEN,
                            List.of(Skin.Tip.Line.value(ui.tr("areas_count"), Integer.toString(dragged.size())))),
                    (int) dragX + 12,
                    (int) dragY - 12);
            return;
        }
        for (int i = 0; i < tabs.size(); i++) {
            Rect t = tabRect(i);
            if (t == null || !t.contains(x, y)) continue;
            String id = tabs.get(i);
            Component name = id.equals(ALL)
                    ? ui.tr("tab_all")
                    : id.equals(UNGROUPED)
                            ? ui.tr("group_none")
                            : id.equals(NEW_GROUP)
                                    ? ui.tr("tab_new_group")
                                    : Component.literal(
                                            ui.groupsWindow.findGroup(id).name());
            List<Skin.Tip.Line> hint = ui.groupsWindow.findGroup(id) == null
                    ? List.of()
                    : List.of(Skin.Tip.Line.note(ui.tr("group_tab_hint"), Skin.MUTED));
            tooltip(g, new Skin.Tip(name, Skin.TITLE, hint), (int) x + 12, (int) y - 12);
            return;
        }
        // The eye of an area that a hidden group keeps off the map says so.
        List<Area> listed = displayedAreas();
        for (int i = 0; i < listed.size(); i++) {
            if (rowRect(i) == null || !eyeRect(i).contains(x, y)) continue;
            Group group = ui.groupsWindow.findGroup(listed.get(i).groupId());
            if (group != null && !group.visible())
                tooltip(
                        g,
                        new Skin.Tip(ui.tr("area_hidden_by_group", group.name()), Skin.TITLE, List.of()),
                        (int) x + 12,
                        (int) y - 12);
            return;
        }
        Area area = !several() && cardShown() ? selectedArea() : null;
        if (area != null && shapeRect().contains(x, y)) {
            Skin.Tip tip = details(area);
            // Left of a window that was dragged to the right edge.
            int beside = r.right() + 4, width = tip.width(ui.mc.font);
            tooltip(
                    g,
                    tip,
                    beside + width > ui.screen.width - 4 ? r.x() - 4 - width : beside,
                    shapeRect().y());
        }
    }

    private void tooltip(GuiGraphicsExtractor g, Skin.Tip tip, int x, int y) {
        Font font = ui.mc.font;
        int width = tip.width(font);
        tip.draw(
                g,
                font,
                Math.max(4, Math.min(x, ui.screen.width - width - 4)),
                Math.max(4, Math.min(y, ui.screen.height - tip.height() - 4)),
                width,
                -2);
    }

    /** The card's picture explained: size, chunks and corners, as in the selection's tooltip. */
    Skin.Tip details(Area area) {
        List<Skin.Tip.Line> lines = new ArrayList<>();
        SelectionBounds b = area.bounds();
        if (area.geometry() instanceof RectangleGeometry) {
            long across = (b.x2() >> 4) - (b.x1() >> 4) + 1, along = (b.z2() >> 4) - (b.z1() >> 4) + 1;
            lines.add(Skin.Tip.Line.value(ui.tr("tip_chunks"), across + " × " + along));
            lines.add(Skin.Tip.Line.GAP);
            for (Corner corner : Corner.values())
                lines.add(Skin.Tip.Line.note(ui.tr(corner.key, corner.coordinates(b)), Skin.TEXT));
        } else
            lines.add(Skin.Tip.Line.note(ui.tr("vertices_count", area.vertices().size()), Skin.TEXT));
        return new Skin.Tip(Component.literal(sizeOf(area)), Skin.AQUA, lines);
    }
}
